# Review against the PAMN wiki best practices

This document compares Tripping with the good-practice articles of the course wiki
(<https://mltechdrawer.github.io/PAMN/>). For each topic it lists what is already implemented, what is
only partly done and what is missing. Items that do not apply to this app are listed at the end with
the reason.

State of the code: `develop` at commit `9a367db` (November 2026), updated after the security rules
(`feature/security-rules`).

Legend: ✅ implemented · ⚠️ partly done · ❌ missing

## Summary

| Status | Count | Main points |
|---|---|---|
| ✅ Implemented | 15 topics | MVVM with one-way data flow, coroutines, design patterns, Compose, Material 3, WCAG work, Firestore with offline cache and security rules, CI with unit tests |
| ⚠️ Partly done | 10 items | TalkBack pass, performance profiling, lifecycle-aware collection, ViewModel size, adaptive layouts, UI tests, static analysis (lint only) |
| ❌ Missing | 5 items | Crash reporting and logging, release signing and distribution, WorkManager retry, privacy policy, release strategies |

## ✅ Implemented

| Wiki article | What the project does |
|---|---|
| Architecture; MVVM | Single activity, Navigation Compose, ViewModels with one `StateFlow` each and intent-style functions; composables hold no business logic. This is MVVM with unidirectional data flow, close to MVI. |
| Base architecture and components; callbacks | No Fragments or long-running Services to manage. UI state survives rotation through the ViewModels and `rememberSaveable` (used on 11 screens). FCM runs in its own `TrippingMessagingService`. |
| Kotlin coroutines | `viewModelScope` for all async work. Blocking and CPU work runs on `Dispatchers.IO` / `Dispatchers.Default` (repositories, [`PhotoCompressor`](../app/src/main/java/com/ulpgc/tripping/data/remote/PhotoCompressor.kt), geocoders). Tests use `kotlinx-coroutines-test`. |
| Design patterns and principles | Repository (`AppDataRepository`, `AuthRepository`); Strategy and Adapter through small `fun interface` services with swappable implementations (Photon, Nominatim); Observer (`StateFlow`, Firestore listeners); Facade (the repositories hide Firestore from the UI); fakes in tests through constructor parameters. |
| Programming languages; frameworks | Kotlin, coroutines, Flow, Jetpack (ViewModel, Navigation) and Jetpack Compose, the stack the course recommends. |
| XML vs Jetpack Compose; technical interfaces | Fully declarative Compose, state hoisting, stateless and reusable components, `@Preview`s, Material 3 components. |
| Interface design | Material 3, bottom navigation, cards, `+` action, dark theme, dialogs only for critical actions, lazy lists, Coil for images, permissions requested only when needed and explained. |
| Accessibility (Shneiderman's eight rules) | Consistent layout and naming; feedback and retry states ([`DataState`](../app/src/main/java/com/ulpgc/tripping/ui/components/DataState.kt), `LoadMoreFooter`); confirmation dialogs; input validation with specific messages; **undo snackbar** for deletions; autocomplete in place search (recognition over recall); onboarding tour. |
| Regulations (WCAG 2.1 AA, EU Directive 2016/2102, RD 1112/2018) | Criteria tracked in [wcag-checklist.md](wcag-checklist.md): contrast checked, touch targets of at least 48 dp, `contentDescription` on meaningful icons, 200 % font size tested, UI in English and Spanish. |
| Databases | Firestore with its built-in offline cache (offline writes sync later), transactions, pagination, documented model and index ([data-model.md](data-model.md)). Small settings in local key-value storage. |
| Sensors and data integration | GPS location with a permission rationale, the system photo picker, external data sources (Photon, Nominatim, OpenFreeMap) behind interfaces, OSM user agent sent on every request. |
| Lifecycle and DevOps; GitHub Actions | Git Flow, Conventional Commits, pull request template, GitHub Actions running the JVM unit tests (157 tests) and Android Lint on every push and pull request. The Worker and the security rules have their own test suites. |
| App deployment (partial basis) | Release build type with R8 optimization enabled; language split disabled so the in-app language switch works from an app bundle. |
| Databases; regulations (data protection) | Firestore security rules for every collection, tested against the emulator (34 tests): users edit only their own documents and can only add or remove their own uid on other people's (likes, follows, follow requests). Updates write only the changed fields. The e-mail is no longer stored in the public profile. See [firebase/README.md](../firebase/README.md). |
| Errors and logging (user side) | Errors are shown as short messages with a Retry action; offline saves are kept and synced later; account deletion is available. |

## ⚠️ Partly done

1. **Accessibility audit** (accessibility, regulations). The emulator audit is done, but the full
   pass with TalkBack is still open, and two criteria are partial: 1.3.2 Meaningful Sequence and
   2.4.2 Page Titled (screen changes are not announced).
2. **Performance profiling** (interface design, coroutines). Memory and frame rate on an emulated
   low-end device (phase 6 of the roadmap in [plan.md](plan.md)) have not been measured.
3. **Lifecycle-aware state collection** (callbacks, coroutines). [`PamnApp.kt`](../app/src/main/java/com/ulpgc/tripping/PamnApp.kt)
   collects the UI state with `collectAsState()`. `collectAsStateWithLifecycle()` would stop
   collecting while the app is in the background. It needs the `lifecycle-runtime-compose`
   dependency.
4. **Single responsibility** (design principles). [`AppViewModel.kt`](../app/src/main/java/com/ulpgc/tripping/ui/viewmodel/AppViewModel.kt)
   has about 1,900 lines and covers map, feed, profile, settings and activity. Splitting it per
   feature would follow the principle better and make the code easier to explain and test.
5. **Key-value storage** (databases). `LanguageStore` and `OnboardingStore` use `SharedPreferences`;
   the wiki recommends moving progressively to DataStore. Low priority, since only two small values
   are stored.
6. **Adaptive layouts** (interface design). There is no `WindowSizeClass` handling, so tablets,
   landscape and foldables show the phone layout stretched.
7. **UI and instrumented tests** (lifecycle and DevOps). Unit tests are extensive, but the only
   instrumented test is the template `ExampleInstrumentedTest`. There are no Compose UI or Espresso
   tests of the main flows.
8. **Functional animations** (technical interfaces, interface design). Only the onboarding is
   animated. `AnimatedVisibility` or `animate*AsState` could make state changes (loading, likes,
   expanding content) easier to follow.
9. **Dependency versions** (errors and logging, maintenance). Some libraries are old
    (`core-ktx` 1.10.1, `lifecycle` 2.6.1, `activity-compose` 1.8.0) and should be updated.

10. **Static analysis in CI** (quality example: ktlint, CI and Gradle). CI runs Android Lint
    (`lintDebug`) in its own job and fails on errors; the first run found 0 errors and 38
    warnings; after two clean-ups and the dependency updates 4 remain (launcher icon details, and AGP 9.5, which
    stays at 9.4.1 until Android Studio supports it). ktlint and detekt are not used; ktlint needs a new Gradle plugin.

## ❌ Missing

1. **Crash reporting and logging** (errors and logging). There is no crash reporter (Firebase
   Crashlytics, Sentry), no logging library (Timber) and no global uncaught-exception handler.
   Errors that happen on users' phones cannot be seen. Crashlytics fits best because Firebase is
   already used; adding it is a new dependency and needs the team's agreement.
2. **Release signing and distribution** (app deployment). There is no release signing
   configuration or keystore process, `versionCode` is still 1, there is no app bundle (AAB) build
   step and no test channel (Firebase App Distribution or a Play internal testing track). For the
   course, a signed release build and a documented versioning scheme would be enough.
3. **Background retry with WorkManager** (base architecture, callbacks). As noted in the README,
   when a trip or stop is saved offline no push notification is ever sent. A WorkManager job that
   reports the event once the network is back would close this gap.
4. **Privacy policy and data transparency** (regulations, sensors and data integration). The app
   stores location, photos and social data, but there is no privacy policy and no explanation of
   what is stored and why. GDPR and Google Play's Data safety form require this before publishing.
5. **Release strategies and analytics** (app deployment). No feature flags, staged rollouts or
   usage analytics. Reasonable to leave out of a course project, but worth naming as future work.

## Not applicable

| Wiki item | Reason |
|---|---|
| Room / SQLite | Firestore's offline cache already gives offline-first behaviour; a second local database would duplicate it. |
| Hilt / dependency injection framework | Dependencies are passed through constructor parameters with defaults, which keeps the ViewModels testable. The project avoids new libraries and layers unless they are needed. |
| Motion and environment sensors (accelerometer, gyroscope, barometer, etc.) | No use case in a travel diary; location is the only sensor needed. |
| Fragments, ContentProviders, bound Services | Not needed in a single-activity Compose app. |
| iOS, Kotlin Multiplatform, Ktor | Outside the scope of a native Android app. |

## Suggested order

1. Switch to `collectAsStateWithLifecycle()` (small; `lintDebug` is already in CI).
2. Decide on Crashlytics and ktlint (both are new dependencies).
3. Do the TalkBack pass and the performance profiling, and record the results in
   [pruebas.md](pruebas.md).
4. Add a privacy policy and a signed release build.

## Notes on the wiki material

Some wiki examples are outdated, so they should not be quoted as-is in the report:

- The coroutines article says `Dispatchers.Default` is used when `launch` gets no dispatcher. In
  fact a coroutine inherits the dispatcher of its parent scope.
- The MVVM article uses LiveData and Data Binding with XML views, not `StateFlow` with Compose.
- The resource-release example uses the deprecated `android.hardware.Camera` API and calls
  `unregisterListener(null)`, which does not unregister the actual listener.
