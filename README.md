# Tripping – Travel Diary and Social Network

Native Android app in **Kotlin** with **Jetpack Compose** (Material 3), built for the course
*Programación de Aplicaciones Móviles Nativas (PAMN)* of the Computer Engineering degree (EII – ULPGC).

**Tripping** is a travel diary with a social side. Each trip consists of stops that appear as colored
pins on a world map, each with a date, a description and photos. Trips are shared with friends in a
chat-style feed, and friends get push notifications when you post something.

| Map | New stop | Feed | Privacy | Activity |
|:---:|:---:|:---:|:---:|:---:|
| <img src="app/src/main/res/drawable-nodpi/onboarding_map.webp" width="150" alt="Map with the pins of a trip"> | <img src="app/src/main/res/drawable-nodpi/onboarding_add.webp" width="150" alt="New stop form"> | <img src="app/src/main/res/drawable-nodpi/onboarding_feed.webp" width="150" alt="Friends feed"> | <img src="app/src/main/res/drawable-nodpi/onboarding_privacy.webp" width="150" alt="Private profile with a follow request"> | <img src="app/src/main/res/drawable-nodpi/onboarding_activity.webp" width="150" alt="Activity screen"> |

## 👥 Authors & Individual Contributions

**Group:** P16 (*Grupo de prácticas 16*)

* **Daniela Melián Salem** ([@daniela280704](https://github.com/daniela280704))
* **Niklas Bergholz Cabrera** ([@nbergholz](https://github.com/nbergholz))

| Area | Daniela Melián Salem | Niklas Bergholz Cabrera |
|------|----------------------|-------------------------|
| **Data** | Data model and Firestore data layer (`data/model/Models.kt`, `data/remote/AppDataRepository.kt`): transactional writes, pagination and live sync | — |
| **Screens** | *Friends* (`ExploreScreen`) and *Profile* with their dialogs and lists (search, followers/following, follow requests) and components (`TripCard`, `TripRow`, `UserRow`, `LoadMoreFooter`, avatars); *TripDetail* and *EditTrip* | *Map* (`MapScreen`, `TripMapView`, clustering and selection), *AddEntry*, *Settings*, *Activity*, *Onboarding*, *Login/Register*, `AuthViewModel` and photo compression (`PhotoCompressor`) |
| **Testing** | JVM unit tests (`AppViewModelTest`, `AuthViewModelTest`, remaining test classes) and test CI in GitHub Actions | Firestore security rules with 34 emulator tests (`firebase/`) and Android Lint in CI |
| **Infrastructure & quality** | — | Push notifications (Cloudflare Worker and FCM), Crashlytics, accessibility (WCAG 2.1 AA), Spanish translation (i18n), build and project configuration |
| **Documentation & delivery** | Project technical report (*Memoria*) and releases `1.1.0` and `1.2.0` (PRs #42 and #44) | `README.md`, `docs/` guides (plan, data model, WCAG) and wiki; releases `1.0.0` and `1.1.0` with Git Flow (PRs #39 and #42) |

Initial screen mockups were designed jointly by both members. Based on the Git history: **127 commits** by Daniela and **88 commits** by Niklas, with cross-reviews via Pull Requests on shared screens and features.

## ✨ Features

* **Welcome tour**: six pages with real screenshots before the first login; it can be replayed from
  *Settings*. Its last page asks whether to turn on notifications; the app never asks on its own
  after login (it can also be done later in *Settings*).
* **Account**: registration with a unique username, login with e-mail **or** username, password reset
  by e-mail and a persistent session.
* **Map** (center tab): **MapLibre** vector map with the pins of your trips in each trip's color.
  Nearby pins are grouped into numbered bubbles. One tap highlights the trip and shows its overview, a
  second tap opens the stop, and a long press creates a new stop at that point. A *My location* button
  centers the map on you; the location permission is only asked there, after explaining why.
* **Creating trips and stops**: the `+` button creates a new trip (name and color) or a stop in an
  existing trip. Places are searched while typing (including whole regions and countries) or picked on
  the map; each stop has a date, a description and several photos. After saving, a snackbar offers
  *Add another stop* to the same trip.
* **Feed** (*Friends* tab): your own trips and those of the people you follow as **chat bubbles** (your
  own on the right), with likes, pagination and a search for people and trips.
* **Trip detail and editing**: ordered stops with date, text and photo gallery. The author can rename
  the trip, change dates, add or remove stops and photos, or delete the trip. Every destructive action
  asks for confirmation, and deleting a trip, removing the profile photo or declining a follow request
  can still be undone from a snackbar for a few seconds.
* **Profile** (right tab): photo, name, stats (trips, followers, following), follower lists and the
  list of trips.
* **Privacy**: a single private-profile switch. A private profile only shows its trips to its
  followers, and new followers send a **follow request** that can be accepted or declined.
* **Push notifications and activity**: real-time notifications for likes, follow requests, and new
  trips and stops of the people you follow. The bell on your own profile opens the activity list,
  grouped per trip (e.g. "anna and 2 others liked …"). Each type can be turned on or off in *Settings*.
* **Settings**: profile photo, username, e-mail, password, private profile, notifications,
  language, welcome tour, log out and **delete account** (with password; removes all the user's
  data and the login).
* **Languages**: English (default) and Spanish, chosen in *Settings*.

Cross-cutting requirements: **WCAG 2.1 AA** accessibility (contrast, 48 dp touch targets, TalkBack
descriptions) and performance on low-end phones (lazy lists, photo compression, Coil).

## 🏗️ Architecture

**MVVM with unidirectional data flow (UDF)** in a single activity (`MainActivity`) with Navigation
Compose.

```
 Compose screens (stateless)  ──events──▶  ViewModel  ──▶  Repositories / services (interfaces)
          ▲                                    │                 │
          └─────────── StateFlow (state) ◀─────┘                 ├─ Firebase Auth
                                                                 ├─ Cloud Firestore
                                                                 ├─ Nominatim / Photon (OpenStreetMap)
                                                                 └─ Cloudflare Worker ──▶ FCM (push)
```

| Layer | Package | Responsibility |
|-------|---------|----------------|
| UI | `ui/screens/`, `ui/components/` | Stateless composables (state in, events out) with `@Preview`s |
| Presentation | `ui/viewmodel/` | One `StateFlow` of state per ViewModel and intent functions; async work in `viewModelScope` |
| Data | `data/remote/` | Every external service behind a small interface with its real implementation |
| Local data | `data/local/` | Device preferences (tour already seen) |
| Notifications | `notifications/` | FCM service, channels and deep links |
| Navigation | `PamnApp.kt` | Routes, bottom bar and navigation graph |

ViewModels receive their dependencies **through the constructor**, with the real implementation as the
default. Unit tests therefore pass *fakes* (`FakeAppDataRepository`, `FakeAuthRepository`, …) and need
no device or network. No dependency injection framework is used.

## 🗄️ Backend and data model

The project uses **Firebase on the free Spark plan** (no credit card, so no Cloud Functions and no
Cloud Storage):

* **Firebase Authentication**: e-mail and password.
* **Firebase Crashlytics**: crash reports from release builds, shown in the Firebase console (debug
  builds report nothing). Release builds upload R8's mapping file, so they need a network connection.
* **Cloud Firestore**: all data, including photos. Photos are compressed on the phone (JPEG, longest
  side 1080 px for the profile and 900 px for trips) and stored as **blobs inside the document**. Each
  device creates its own local copy to display it with Coil.
* **Live sync**: snapshot listeners limited to the own profile and the feed, and **every change runs in
  a transaction**, so a change made on another device is never lost.

| Collection | Content |
|------------|---------|
| `users/{uid}` | Profile: `username`, `realname`, `is_private`, photo (`avatar_photo`), relations as id lists (`follower_ids`, `following_ids`, `pending_requests`) |
| `usernames/{username}` | Atomic claim of the username with the account's e-mail (login by username), written in the same transaction that creates or renames the profile |
| `trips/{tripId}` | Trip: `name`, `author_id`, `pin_color`, `created_at`, `liked_by` and an **ordered `places` array** with the stops (name, date, description, coordinates, place kind and photos), plus `photo_blobs` |
| `user_private/{uid}` | Private data: FCM tokens of the devices and notification preferences |
| `users/{uid}/notifications/{id}` | Entries of the activity list; only the Worker writes them |

**Main decisions**

* Stops are an **array inside the trip**, not a subcollection: a whole trip is one read, and the map
  selects stops by index.
* The app **never downloads whole collections**: every read is a filtered, ordered and limited query
  (pages of 20, `startAfter`). The feed queries `trips where author_id in [me, …following]` in chunks
  of 30 ids, Firestore's limit for `in`.
* **Security rules** ([`firebase/firestore.rules`](firebase/firestore.rules), tested against the local
  emulator): every user edits only their own documents; on other people's documents they can only add
  or remove their own uid (like, follow, follow request). Updates therefore write only the fields that
  changed.
* The feed and profiles need the **composite index** `trips (author_id ASC, created_at DESC)`, which
  exists in the Firebase console.

## 🔔 Push notifications

Sending an FCM message requires a service account key, which must never ship inside the APK, and Cloud
Functions need the paid plan. A free **Cloudflare Worker** ([`notify-worker/`](notify-worker/),
TypeScript) therefore holds the key as a secret and sends the messages:

1. The app saves the change to Firestore (e.g. a like).
2. On success, it calls `POST /notify` with the user's **Firebase ID token** and only says *what
   happened* (`{ "type": "LIKE", "tripId": "…" }`).
3. The Worker verifies the token, **checks in Firestore that the event really happened** and finds the
   recipients itself. It never trusts recipients or texts sent by the app.
4. It writes the activity entry, respects each recipient's preferences and sends an FCM data message to
   every device. A key in Cloudflare KV prevents duplicates (e.g. like / unlike / like).
5. The app shows the notification (one channel per type; details hidden on the lock screen if the
   system asks for it). Tapping it opens the trip or the follow requests.

## 🗺️ External services

* **Map**: MapLibre with **OpenFreeMap** vector tiles (no API key), with the visible attribution
  "© OpenFreeMap © OpenMapTiles © OpenStreetMap".
* **Place search**: **Photon** (komoot), while typing, after a 350 ms pause and biased to the visible
  map area.
* **Reverse geocoding** (name of a point on the map): **Nominatim**. Its usage policy forbids
  autocomplete, so it is only called after an explicit action.

## 🚀 Technologies and versions

Source of truth: [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

| Tool | Version |
|------|---------|
| Kotlin / Jetpack Compose BOM | 2.4.21 / 2026.11.01 |
| Gradle / Android Gradle Plugin | 9.9.2 / 9.4.1 |
| Navigation Compose | 2.10.2 |
| Firebase BOM (Auth, Firestore, Messaging, Crashlytics) | 35.2.0 |
| MapLibre Android | 13.8.0 |
| Coil | 2.7.0 |
| `minSdk` / `compileSdk` / `targetSdk` | 24 (Android 7.0) / 37.1 / 37 |
| `applicationId` / `versionName` | `com.ulpgc.tripping` / 1.2.0 |

## 🛠️ Build and test

1. Install **Android Studio** (with its bundled JDK) and clone the repository:
   ```bash
   git clone https://github.com/nbergholz/PAMN.git
   ```
2. Open the project and sync Gradle. `app/google-services.json` is already in the repository: it only
   holds the Firebase client configuration, which ships inside every APK anyway. Data access is
   controlled by the security rules.
3. Run on an emulator or device with **API 24 or higher**.

| Check | Command (on Windows, `gradlew.bat`) |
|-------|-------------------------------------|
| Unit tests (JVM, no device) | `./gradlew testDebugUnitTest` |
| Debug APK | `./gradlew assembleDebug` |
| Android Lint | `./gradlew lintDebug` |
| Full build with lint and tests | `./gradlew build` |
| Worker tests | `npm test` inside `notify-worker/` |
| Firestore rules tests (local emulator, needs Java) | `npm test` inside `firebase/` |

The unit tests (JUnit 4, more than 100) cover the ViewModel logic with fakes, the Photon parser, pin
clustering, activity grouping and the welcome tour. GitHub Actions
([`.github/workflows/android-tests.yml`](.github/workflows/android-tests.yml)) runs them and Android
Lint on every push to the Git Flow branches and on every pull request into `develop` or `main`. Lint
runs as a separate job and fails only on errors; its warnings are listed in the job log, and the full
HTML report is attached to each run as the `lint-report` artifact.

## ⚠️ Known limitations

* Searches are **case-sensitive prefix** searches ("nic" finds "nicolas", "NIC" does not).
* The map loads the user's **100 most recent trips**.
* Photos share Firestore's **1 MiB per document** limit, so a trip with a very large number of photos
  could reach it.
* If the phone is offline when saving, the change syncs later, but **no push notification** is sent
  for that event.
* A new trip or stop is pushed to at most **40 devices** (subrequest limit of Cloudflare's free plan).
* After an account is deleted, entries about it can remain in **other users' activity lists** (only
  the Worker and their owners may delete them).

## 📚 Further documentation

* [docs/plan.md](docs/plan.md): product vision, architecture, design system, screen specification and roadmap.
* [docs/data-model.md](docs/data-model.md): every stored field, the queries with their page sizes,
  transactions and live sync, how photos are stored.
* [docs/wcag-checklist.md](docs/wcag-checklist.md): status of all 50 WCAG 2.1 A/AA criteria, with
  evidence and the open items.
* The course report (`MEMORIA PAMN.md` in the delivery folder, Spanish): the ten sections with the
  tests, manual cases, error cases and their fixes.
* [notify-worker/README.md](notify-worker/README.md): the push Worker's API, checks, duplicate
  protection, free-plan limits and deployment.
* [firebase/README.md](firebase/README.md): the Firestore security rules, what each one allows, their
  tests and how to publish them.
* [AGENTS.md](AGENTS.md): code conventions, commands and repository rules.

## 🌿 Workflow: Git Flow

The team works with **Git Flow** and reviews through **Pull Requests** on GitHub.

| Branch | From | Into | Use |
|--------|------|------|-----|
| `main` | — | — | Production. **Protected**: only updated through a PR approved by the other team member. |
| `develop` | `main` | — | Integration and next release. |
| `feature/<name>` | `develop` | `develop` | A new feature or a specific task. |
| `release/<x.y.z>` | `develop` | `main` + `develop` | Preparing a delivery (versioning, polish). |
| `hotfix/<x.y.z>` | `main` | `main` + `develop` | Urgent fix in production. |

### Day to day (feature)

```bash
git checkout develop
git pull origin develop
git flow feature start short-name          # creates feature/short-name

# ... work and commit with Conventional Commits ...
git add -A
git commit -m "feat(map): cluster trip pins"

git push -u origin feature/short-name
# Open a PR (feature/… → develop) and wait for the other member's approval
git flow feature finish short-name         # after the merge, clean up the local branch
```

### Deliveries (release)

```bash
git flow release start 1.0.0               # from develop
# ... fix details, update version and changelog ...
git push -u origin release/1.0.0
# PR release/1.0.0 → main (needs approval). After the merge:
git checkout develop && git merge main && git push origin develop
git flow release finish 1.0.0              # creates the tag on main
git push origin main --tags
```

### Urgent fixes (hotfix)

```bash
git flow hotfix start 1.0.1                # from main
git push -u origin hotfix/1.0.1
# PR hotfix/1.0.1 → main; then merge into develop as well (or a PR to develop)
git flow hotfix finish 1.0.1
```

### Team rules

1. **Never** push directly to `main`: always a Pull Request with **1 approval**.
2. All new work starts in `feature/*` from `develop`.
3. Commits follow **[Conventional Commits](https://www.conventionalcommits.org/)**: `feat:`, `fix:`,
   `refactor:`, `docs:`, `test:`, `chore:`.
4. Before opening a PR: build without errors and test on an emulator or device (API 24+).
5. Every PR fills in the template [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md).
6. `main` and `develop` always live on the remote (`git pull` before starting work).
