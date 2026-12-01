# AGENTS.md

Guidance for coding agents working on **Tripping**, a native Android travel diary and social app
(Kotlin, Jetpack Compose, Material 3) built for the PAMN course at ULPGC.

- Product vision, architecture, screen specification and roadmap: [docs/plan.md](docs/plan.md)
- Overview, setup, known limitations and Git Flow: [README.md](README.md)
- Implemented Firestore data model and queries: [docs/data-model.md](docs/data-model.md)
- Accessibility status per WCAG 2.1 criterion: [docs/wcag-checklist.md](docs/wcag-checklist.md); keep it
  in sync when accessibility changes.
- Test overview, manual test cases and bugs found: [docs/pruebas.md](docs/pruebas.md); draft of
  the course report: [docs/memoria.md](docs/memoria.md). Both are written in **Spanish**.
- Push Worker (API, checks, limits, deployment): [notify-worker/README.md](notify-worker/README.md)
- Security rules and their tests: [firebase/README.md](firebase/README.md)

## Commands

Run from the repository root. On Windows use `gradlew.bat`, elsewhere `./gradlew`.

| Task | Command |
|------|---------|
| Build debug APK | `gradlew.bat assembleDebug` |
| Unit tests (JVM, no device needed) | `gradlew.bat testDebugUnitTest` |
| Android Lint (as in CI) | `gradlew.bat lintDebug` |
| Full build incl. lint and tests | `gradlew.bat build` |
| Single test class | `gradlew.bat testDebugUnitTest --tests "com.ulpgc.tripping.AppViewModelTest"` |

**Build output location:** when the project path is longer than 140 characters, `app/build.gradle.kts`
redirects the build directory to `%TEMP%/pamn-build/app` (Windows MAX_PATH workaround). Look for
APKs and test reports there, not in `app/build/`. Do not remove this workaround.

## Verifying changes

1. After every change, run `testDebugUnitTest` and `assembleDebug` (or `build`). Both must pass.
2. **Do not use the Android Studio emulator or a device unless the user explicitly asks for it.**
3. If the emulator was not used, end your report with a clear note that the change still has to be
   tested manually in the emulator (API 24+), and say what to check there (screens, flows).
4. Instrumented tests (`app/src/androidTest`, `connectedAndroidTest`) need a running emulator, so the
   same rule applies to them.
5. To log in when testing in the emulator, use the test account: username **`test`**, password
   **`passwort`**. A second test account can be accessed via: username **`test2`**, password **`passwort`**. A third
   account, **`Pedro`** (`test3@gmail.com`, password **`passwort`**), holds the demo trips shown in the
   onboarding screenshots; keep its content tidy. Do not use or create other accounts for testing unless told to.

## Git rules

The team uses **Git Flow** (see README). These rules are strict:

- **Never push.** Do not run `git push` or open/merge PRs unless the user explicitly asks for it
  in that moment.
- **Never commit, merge or make changes on `main`.** If the current branch is `main`, stop and ask
  the user which branch to use. Also do not commit directly on `develop`.
- New work goes in a `feature/<short-name>` branch created from `develop`
  (`git flow feature start <short-name>`). Releases (`release/x.y.z`) and hotfixes (`hotfix/x.y.z`)
  follow Git Flow and are only started when the user asks.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/):
  `feat:`, `fix:`, `refactor:`, `docs:`, `test:`, `chore:`, optional scope, e.g.
  `feat(map): cluster trip pins`.
- PRs (only when asked) target `develop` from `feature/*` and fill in
  [.github/PULL_REQUEST_TEMPLATE.md](.github/PULL_REQUEST_TEMPLATE.md) (Spanish).
- Never commit `local.properties`, keystores, service account keys or other secrets.
  `app/google-services.json` is committed **on purpose**: the repository is private, and the file
  only holds the Firebase client configuration, which ships inside every APK anyway. Data access is
  protected by the Firebase security rules, not by this file.

## Current state

docs/plan.md describes the app as it is built; open items are at the end of its roadmap (section 7)
and work outside the current scope is in section 8. Keep it in sync when a feature changes. If docs/plan.md and the code disagree, follow the
code:

- Package is `com.ulpgc.tripping`; the current layout is in docs/plan.md section 2.2.
- No Hilt, no Room, no `domain` layer yet. Do not add new libraries or layers without asking.
- **Firebase is connected** (Spark plan, no Cloud Functions): Crashlytics (release builds only), Auth (`FirebaseAuthRepository`) and
  Firestore (`FirebaseAppDataRepository`). Photos (profile and trips) are compressed
  (`PhotoCompressor`) and stored as **blobs in Firestore**; Cloud Storage is not used. They are the
  default implementations passed to the ViewModels. The stored data
  model is described in [docs/data-model.md](docs/data-model.md) and the code (`AppDataRepository`, `AuthRepository`) is
  the source of truth. Keep that file (and the short summaries in README.md and docs/plan.md section 4) in sync when the stored
  model changes.
- `data/PreviewData.kt` only feeds `@Preview`s; the app itself never reads it.
- Firestore **security rules** cover every collection (`firebase/firestore.rules`, tested with
  `npm test` in `firebase/` against the local emulator, published by copying them into the Firebase
  console). They compare documents before and after a write, so repository updates must keep
  writing **only the changed fields** (`changedFields`); update the rules and their tests whenever a
  write changes. The e-mail is not stored in `users/{uid}`, only in the `usernames` claim.
- Open points of the backend (see README.md, "Known limitations"): the composite index
  `trips (author_id ASC, created_at DESC)` has to exist in the Firebase console, and EXIF rotation is
  not applied to uploaded photos.
- **Push notifications are built** (details in [notify-worker/README.md](notify-worker/README.md)):
  FCM plus the Cloudflare Worker in `notify-worker/` (TypeScript, deployed with Wrangler; on Windows
  run its `npm test` from a path with an upper-case drive letter, `C:\...`, or Vitest fails with
  "failed to find the runner"). The app only reports what happened; the Worker verifies the ID
  token, checks the event in Firestore, derives the recipients itself, writes the activity entry and
  dedupes with KV. Keep its README in sync when the Worker API changes. Likes, follow
  requests, new trips and new stops are pushed. The Activity screen (bell on the own profile) and
  the notification switches in Settings are built.
  The Worker reads Firestore with field masks only (documents hold photo blobs). The app side lives
  in `data/remote/PushNotifier.kt`, `DeviceTokens.kt`, `ActivityRepository.kt`, the `notifications/`
  package and `ui/screens/ActivityScreen.kt`. The Worker's service account key is a Cloudflare secret and must never
  be committed.
- The onboarding tour (`ui/screens/OnboardingScreen.kt`) shows real screenshots stored in
  `res/drawable-nodpi/onboarding_*.webp`. When a screen they show changes noticeably, retake them in
  the emulator with the demo account **`Pedro`** (`test3@gmail.com`, password **`passwort`**), crop
  the status and gesture bars (720 x 1516 px WebP) and keep the descriptions in `onboardingPages` in sync.

## Architecture and code conventions

- Single activity, Navigation Compose, **MVVM** with unidirectional data flow.
- `ui/viewmodel/`: ViewModels hold UI state in one `StateFlow` and expose intent-style functions.
  Async work runs in `viewModelScope`.
- `ui/screens/` and `ui/components/`: composables stay stateless (state in, events out), contain no
  business logic and no network/database calls. Add `@Preview`s for new UI.
- `data/remote/`: every external service sits behind a small interface (`fun interface`) with a real
  implementation (e.g. `NominatimGeocoder`, `PhotonPlaceSearch`) or a mock. ViewModels receive them
  as constructor parameters with defaults, so tests can pass fakes (e.g. `FakeAppDataRepository`,
  `FakeAuthRepository` in the tests). Larger services may use a regular `interface`
  (`AppDataRepository`, `AuthRepository`). Keep this pattern for new services (e.g. notifications).
- `ui/theme/`: use theme colors and typography, no hard-coded colors in screens.
- Code, identifiers and comments and PR texts in **English**. README in **English** (the professor reads it).
  Other Markdown files are English too, except `docs/memoria.md` and `docs/pruebas.md` (Spanish,
  source of the course report); keep their facts (test counts, bugs, features) up to date.
- UI texts live in `res/values/strings.xml` (English) **and** `res/values-es/strings.xml` (Spanish, Spain,
  informal "tú"); never hard-code them in Kotlin. Every new string needs both entries with the same
  name and placeholders. Previews and `PreviewData.kt` may use plain demo texts.
- No leftover `println` / `Log` debug output.

## External services

- **Map:** MapLibre with OpenFreeMap vector tiles (no API key). The attribution
  "© OpenFreeMap © OpenMapTiles © OpenStreetMap" must stay visible.
- **Reverse geocoding:** Nominatim. Its usage policy forbids autocomplete, so never call it while
  the user types.
- **Text search / autocomplete:** Photon (`photon.komoot.io`), debounced (350 ms) and biased to
  the visible map area.
- Send the shared `OSM_USER_AGENT` header on every OSM request.

## Quality requirements

- `minSdk` 24: check API levels before using newer Android APIs.
- Accessibility (WCAG 2.1 AA): sufficient contrast, touch targets of at least 48 dp,
  `contentDescription` on meaningful icons and images.
- Performance on low-end devices: lazy lists, Coil for images, no heavy work on the main thread.

## Tests

- Unit tests live in `app/src/test/java/com/ulpgc/tripping/` (plain JUnit 4).
- Test ViewModel logic by passing fake implementations of the `data/remote` interfaces.
- `org.json` is a real test dependency because `android.jar` only ships empty stubs; parsers such as
  the Photon parser can therefore be tested on the JVM.
- Add or update tests for logic you change.
- GitHub Actions (`.github/workflows/android-tests.yml`) runs `testDebugUnitTest` and `lintDebug` on
  pushes and PRs; keep its SDK package in sync with `compileSdk`. Lint fails the build on errors only,
  so new code must not introduce lint errors.
