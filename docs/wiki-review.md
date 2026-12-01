# Review against the PAMN wiki best practices

This document compares Tripping with the good-practice articles of the course wiki
(<https://mltechdrawer.github.io/PAMN/>). For each topic it lists what is already implemented, what is
only partly done and what is missing. Items that do not apply to this app are listed at the end with
the reason.

State of the code: `feature/wiki-improvements` (26 November 2026), after the security rules, the
separate Android Lint job, the lint clean-ups, the dependency updates, the replacement of deprecated
Compose APIs and the switch to lifecycle-aware state collection.

Legend: ✅ implemented · ⚠️ partly done · ❌ missing

## Summary

| Status | Count | Main points |
|---|---|---|
| ✅ Implemented | 17 topics | MVVM with one-way data flow, coroutines, design patterns, Compose, Material 3, WCAG work, Firestore with offline cache and security rules, CI with unit tests and Android Lint, up-to-date dependencies, lifecycle-aware state collection |
| ⚠️ Partly done | 5 items | Frame rates on a real phone, key-value storage (DataStore), functional animations, static analysis (lint only), logging of caught errors |
| ❌ Missing | 1 item | Release strategies and analytics |

## ✅ Implemented

| Wiki article | What the project does |
|---|---|
| Architecture; MVVM | Single activity, Navigation Compose, ViewModels with one `StateFlow` each and intent-style functions; composables hold no business logic. This is MVVM with unidirectional data flow, close to MVI. |
| Base architecture and components; callbacks | No Fragments or long-running Services to manage. UI state survives rotation through the ViewModels, `rememberSaveable` and `rememberTextFieldState` (11 files). FCM runs in its own `TrippingMessagingService`. |
| Lifecycle-aware state collection | [`PamnApp.kt`](../app/src/main/java/com/ulpgc/tripping/PamnApp.kt) collects the UI state of both ViewModels with `collectAsStateWithLifecycle()` (`lifecycle-runtime-compose`), so collection and recomposition stop while the app is in the background. The repositories' Firestore listeners still run in `viewModelScope`; pausing them would need `stateIn(WhileSubscribed)`. |
| Kotlin coroutines | `viewModelScope` for all async work. Blocking and CPU work runs on `Dispatchers.IO` / `Dispatchers.Default` (repositories, [`PhotoCompressor`](../app/src/main/java/com/ulpgc/tripping/data/remote/PhotoCompressor.kt), geocoders). Tests use `kotlinx-coroutines-test`. |
| Design patterns and principles | Repository (`AppDataRepository`, `AuthRepository`); Strategy and Adapter through small `fun interface` services with swappable implementations (Photon, Nominatim); Observer (`StateFlow`, Firestore listeners); Facade (the repositories hide Firestore from the UI); fakes in tests through constructor parameters. |
| Programming languages; frameworks | Kotlin, coroutines, Flow, Jetpack (ViewModel, Navigation) and Jetpack Compose, the stack the course recommends. |
| XML vs Jetpack Compose; technical interfaces | Fully declarative Compose, state hoisting (also for password fields, which hold their text in a hoisted `TextFieldState`), stateless and reusable components, `@Preview`s, Material 3 components. |
| Interface design | Material 3, bottom navigation, cards, `+` action, dark theme, dialogs only for critical actions, lazy lists, Coil for images, permissions requested only when needed and explained. |
| Accessibility (Shneiderman's eight rules) | Consistent layout and naming; feedback and retry states ([`DataState`](../app/src/main/java/com/ulpgc/tripping/ui/components/DataState.kt), `LoadMoreFooter`); confirmation dialogs; input validation with specific messages; **undo snackbar** for deletions; autocomplete in place search (recognition over recall); onboarding tour. |
| Regulations (WCAG 2.1 AA, EU Directive 2016/2102, RD 1112/2018) | Criteria tracked in [wcag-checklist.md](wcag-checklist.md): contrast checked, touch targets of at least 48 dp, `contentDescription` on meaningful icons, 200 % font size tested, UI in English and Spanish. |
| Databases | Firestore with its built-in offline cache (offline writes sync later), transactions, pagination, documented model and index ([data-model.md](data-model.md)). Small settings in local key-value storage. |
| Sensors and data integration | GPS location with a permission rationale, the system photo picker, external data sources (Photon, Nominatim, OpenFreeMap) behind interfaces, OSM user agent sent on every request. |
| Lifecycle and DevOps; GitHub Actions | Git Flow, Conventional Commits, pull request template. GitHub Actions runs two parallel jobs on every push and pull request: the JVM unit tests (157 tests) and Android Lint, which prints every warning in the log and attaches the HTML report as the `lint-report` artifact. The Worker and the security rules have their own test suites. |
| Maintenance; dependency updates | Libraries and tools are current (November 2026): Compose BOM 2026.11, AndroidX core 1.19, lifecycle 2.11, Firebase BoM 35, Kotlin 2.4, Gradle 9.9, `compileSdk` 37.1. The Compose APIs these versions deprecate were replaced (`SecureTextField` for passwords, `rememberBottomSheetState`, `LocalWindowInfo`, `LocalResources`). Two exceptions on purpose: AGP stays at 9.4.1 because Android Studio cannot sync with 9.5 yet, and push registration keeps the FCM token API, which Firebase deprecates but still supports. |
| App deployment (partial basis) | Release build type with R8 optimizing the whole app (a smoke test of the release APK passed); language split disabled so the in-app language switch works from an app bundle. |
| Databases; regulations (data protection) | Firestore security rules for every collection, tested against the emulator (34 tests): users edit only their own documents and can only add or remove their own uid on other people's (likes, follows, follow requests). Updates write only the changed fields. The e-mail is no longer stored in the public profile. See [firebase/README.md](../firebase/README.md). |
| Errors and logging (user side) | Errors are shown as short messages with a Retry action; offline saves are kept and synced later; account deletion is available. |

## ⚠️ Partly done

1. **Performance profiling** (interface design, coroutines). Measured on the emulator with 2 cores
   ([pruebas.md](pruebas.md), section 3.4): Java memory is low and stable, process death and
   trim-memory are handled. Frame times are not meaningful on this emulator (the system Settings app
   drops as many frames). Two bugs were found: the release build crashed on start because of R8's
   partial mode (bug 12, fixed: R8 now optimizes the whole app), and every visit to the Map tab keeps
   about 6 MB of native memory inside MapLibre's Vulkan renderer (bug 13, fixed: the Map tab now
   keeps one map for the whole session). 2 GB RAM could not be emulated with the API 37 image.
2. **Key-value storage** (databases). `LanguageStore` and `OnboardingStore` use `SharedPreferences`;
   the wiki recommends moving progressively to DataStore. Low priority, since only two small values
   are stored.
3. **Functional animations** (technical interfaces, interface design). Only the onboarding is
   animated. `AnimatedVisibility` or `animate*AsState` could make state changes (loading, likes,
   expanding content) easier to follow.
4. **Static analysis in CI** (quality example: ktlint, CI and Gradle). Android Lint runs in its own CI
   job and fails on errors. The first run found 0 errors and 38 warnings; after two clean-ups and the
   dependency updates 4 remain: three launcher icon details and the AGP 9.5 update, which waits for
   Android Studio. ktlint and detekt are not used; ktlint needs a new Gradle plugin.
5. **Crash reporting and logging** (errors and logging). Firebase Crashlytics reports crashes from
   release builds with their stack trace, device and Android version; the Gradle plugin uploads R8's
   mapping file with every release build, so the traces are readable. Debug builds report nothing
   (`firebase_crashlytics_collection_enabled` is set per build type in `app/build.gradle.kts`). Still
   open: errors the app catches and shows with a Retry action are not reported
   (`recordException`), and there is no logging library (Timber).

## ❌ Missing

1. **Release strategies and analytics** (app deployment). No feature flags, staged rollouts or
   usage analytics. Reasonable to leave out of a course project, but worth naming as future work.

## Before publishing on Google Play

Not needed for the course, but required before a real release:

* **Privacy policy and Data safety form** (regulations, sensors and data integration). The app
  stores location, photos and social data. Google Play requires a privacy policy at a public URL
  and the Data safety form, and the GDPR requires explaining what is stored, why, who can see it,
  which outside services receive data (Firebase, Cloudflare, OpenFreeMap, Photon, Nominatim) and
  how to delete it, with a contact address. Crashlytics also sends crash data, device details and an
  installation ID to Google, which the policy and the form must name.

## Not applicable

| Wiki item | Reason |
|---|---|
| Room / SQLite | Firestore's offline cache already gives offline-first behaviour; a second local database would duplicate it. |
| Hilt / dependency injection framework | Dependencies are passed through constructor parameters with defaults, which keeps the ViewModels testable. The project avoids new libraries and layers unless they are needed. |
| Motion and environment sensors (accelerometer, gyroscope, barometer, etc.) | No use case in a travel diary; location is the only sensor needed. |
| Fragments, ContentProviders, bound Services | Not needed in a single-activity Compose app. |
| iOS, Kotlin Multiplatform, Ktor | Outside the scope of a native Android app. |

## Notes on the wiki material

Some wiki examples are outdated, so they should not be quoted as-is in the report:

- The coroutines article says `Dispatchers.Default` is used when `launch` gets no dispatcher. In
  fact a coroutine inherits the dispatcher of its parent scope.
- The MVVM article uses LiveData and Data Binding with XML views, not `StateFlow` with Compose.
- The resource-release example uses the deprecated `android.hardware.Camera` API and calls
  `unregisterListener(null)`, which does not unregister the actual listener.
