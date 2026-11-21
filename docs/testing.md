# Testing and validation

This document collects the testing of **Tripping**: the automated tests that run on every build and
in CI, the manual test cases with their results, the tested environment, and the bugs found with
their fixes. It is the basis of the *Testing and validation* section of the project report
([report.md](report.md)).

---

## 1. Test environment

| Item | Version / detail |
|---|---|
| Emulator used for manual tests | `Medium_Phone_API_37.0` (Android API 37) |
| Minimum version supported by the app | `minSdk 24` (Android 7.0); manual tests are repeated on a low API level where relevant |
| Local test environment | Windows + Android Studio JBR (Java 17), Gradle 9.6 (wrapper) |
| CI (GitHub Actions) | `ubuntu-latest`, Java 17 (Temurin), workflow [`.github/workflows/android-tests.yml`](../.github/workflows/android-tests.yml) |
| Test accounts | `test` / `passwort` and `test2` / `passwort`; `Pedro` holds the demo trips. No other test accounts are created |

**Running the automated tests** (from the repository root):

```bash
# Windows
gradlew.bat testDebugUnitTest     # JVM tests only
gradlew.bat assembleDebug         # builds the app

# Linux/macOS
./gradlew testDebugUnitTest
```

On GitHub Actions the workflow runs on every push to `feature/**`, `release/**`, `hotfix/**`,
`develop` and `main`, and on every pull request into `develop` or `main`, so each PR shows whether
the whole suite passes before it is merged.

---

## 2. Automated tests

**Total: 140 tests, 0 failures** (plain JUnit 4, no device; they run on the JVM).

| Test class | Tests | What it checks |
|---|---:|---|
| `AppViewModelTest` | 93 | Logic of the shared ViewModel: feed, trips, stops, map and selection, profile, searches, follows, likes, photos, activity and notifications, pagination, undo of removals, and **every error path with its rollback** |
| `AuthViewModelTest` | 21 | Sign-up, login, logout, restored session, password change and recovery, validation and Firebase Auth errors (including errors leaking between forms) |
| `OnboardingTest` | 5 | Welcome tour: start screen on first launch / after the tour / when signed in, six pages, notification permission asked only on the last page |
| `MapClusterTest` | 4 | Clustering of nearby pins: the selected trip is never clustered, the long-press preview clusters everything |
| `ActivityTest` | 4 | Activity screen: grouping of entries, summary of actors, age in minutes/hours/days |
| `PhotonParserTest` | 4 | Parser of the place search: empty or broken responses, countries with bounds, duplicates dropped |
| `RecoverableUsernameTest` | 3 | Username recovery (fallback to the e-mail address) |
| `TripDatesTest` | 3 | Date labels: local day vs. UTC, stable time on any device |
| `TripDraftSerializationTest` | 3 | Serialization of the trip editor draft (survives screen rotation) |

### 2.1 Error situations covered

Each one checks the **rollback** (the state goes back to the original) and the **warning to the
user** (`writeError` / message), not just that nothing crashes:

| Code under test | Verified behavior |
|---|---|
| `createTrip` with the write rejected | The optimistic trip disappears from the feed, the profile and the post count; the user is warned |
| `updateTrip` with the upload of a draft photo rejected | The photo is dropped from the draft (no local URI reaches Firestore) and the user is warned; the rest of the edit is still saved |
| `addPlaceToTrip` with the write rejected | The optimistic stop is rolled back; the map selection falls back to the trip |
| `removeProfilePhoto` rejected (after the undo snackbar) | The previous photo comes back (the optimistic state does not mislead) |
| `deleteTrip` rejected | The trip reappears and the user is warned |
| Pagination (`loadMoreFeed`) with a network failure | `feedPageError` is set, no half page is appended, the retry loads the page from the same cursor |
| Like / follow / settings with a failed write | Optimistic change reverted, atomic batch unchanged, warning |
| E-mail change | If Firestore rejects it, the e-mail is **also reverted in Firebase Auth** (both systems stay consistent) |
| Loading data with the network down | `loadError` instead of a crash; a second attempt clears it |
| Double tap on Save | Only **one** trip is created and the followers are notified once; a different trip saved meanwhile is still created |
| Double tap on "Accept" (follow request) | The follower is added only once (idempotent) |

### 2.2 Concurrency and changes from other devices

- A like from another device survives a local edit (transaction over the latest stored copy).
- Signing out stops the snapshot listeners: a late event does not leak into the next session.
- Following a public profile writes both documents in **one batch** (atomicity).
- Optimistic changes are reverted when the write fails.

### 2.3 Performance and privacy invariants

- The feed and the profile load **page by page** (never whole collections) with a `startAfter`-style cursor.
- Searches are server-side prefix queries (they do not download the collection).
- Private or locked profiles do not leak trips or profile data into results.
- Photos never send local URIs to Firestore: they are stored as a blob first.

---

## 3. Manual test cases

Environment: emulator `Medium_Phone_API_37.0` (API 37), accounts `test` and `test2`. The result
column is filled in on every run:

| Precondition | Action | Expected result | Actual result |
|---|---|---|---|
| No saved session | Open the app and log in with `test` / `passwort` | Logs in and shows the feed | — |
| Sign-up form | Sign up with a username that already exists | Error on the sign-up form, not on the login form | — |
| Active session | Close and reopen the app | Logs in without asking for the password | — |
| Feed with more than 20 trips | Scroll to the end of the feed | Loads the next page without flickering; at the end, "no more" | — |
| Map, no trip selected | Long press on a spot → **Save** | The trip is created and its pin is selected | — |
| Same, Save tapped twice very quickly | Double tap on **Save** | Only **one** trip is created (regression of bug 6) | — |
| Existing trip | Add a stop from *Add Entry* | The stop and its pin appear; the trip keeps its position in the feed | — |
| Trip editor | Change name, stops and a photo caption; save; reopen | The changes persist | — |
| Own trip | Delete it | It disappears from the feed, the profile and the map | — |
| Airplane mode on | Try to save a change to a trip | Error warning and the change is reverted on screen (the trip is not left half-saved) | — |
| Airplane mode + scroll to the end of the feed | Wait for the page to fail, turn the network back on, tap retry | Page error warning; the retry loads the complete next page | — |
| Public profile of `test2` | Follow it from the profile | The profile shows "following" and its trips enter the feed | — |
| Private profile of `test2` | Send a follow request | The request stays pending; the content stays locked until it is accepted | — |
| Profile | Pick a photo from the gallery | The photo appears on the profile and in the bottom bar | — |
| Profile with photo | Restart the app | The photo is still there (blob in Firestore) | — |
| Profile with photo | Remove the photo | The initial comes back; "Undo" in the snackbar restores the photo | — |
| Trip with a new photo | Add a photo to a stop and save | Saved **without an error warning**; the photo shows when the trip is opened | — |
| Trip with photo | Restart the app | The photo is still there (blob in the trip document) | — |
| `test2` likes a trip of `test` | Open the app as `test` | The bell shows new activity; the entry appears on the activity screen | — |
| Activity screen | Open an entry | Only that entry is marked as read | — |
| Map with several pins close together | Zoom out | Nearby pins are grouped into a cluster; the selected trip is never clustered | — |
| Search | Type a prefix of a person or trip | Only values that **start** with it match | — |

---

## 4. Bugs found and fixes

| # | Bug | How it was found | Fix |
|---|---|---|---|
| 1 | Every uploaded photo was rejected in the bounds decode pass | Manual test with real photos | `93b9d8c`: photos are no longer rejected in that pass |
| 2 | Trip photos were **never saved** (404 from Cloud Storage); the tests stayed green because they ran against a fake | Manual test + integration test against real Firebase | `a4eb63e`: migration to blobs in Firestore (no Cloud Storage, which would need a paid plan) |
| 3 | `saveTripPhoto` did not return `Unit` and no longer compiled after the signature change | Local build | `899b905` |
| 4 | CI failed with `Permission denied` on `gradlew` | First GitHub Actions run | Execute permission `100755` on the wrapper |
| 5 | CI failed with `Failed to find package 'platforms;android-37'` | Second GitHub Actions run | `52ee095`: the real package is `platforms;android-37.0` |
| 6 | A double tap on **Save** could create two duplicate trips | New test (`a double tap on Save stores a single trip`) | Guard in `createTrip` (same input → same trip) + flag in `AddEntryScreen.save()` |
| 7 | After a rejected stop write, the map selection pointed to a pin that no longer existed | New test (`a stop that could not be saved rolls the trip back and warns`) | The rollback in `mutateTrip` falls back to `TripSelected` for the trip |
| 8 | The double-tap guard of bug 6 dropped a *different* trip saved while the first write was still in flight | Code review | The guard only matches a repeated call with the same input; trip ids stay unique within one millisecond |

---

## 5. Evidence

- **CI:** every run is recorded in the repository's *Actions* tab (runs of the `feature/*` branches
  and of the PRs into `develop`). Last green suite: 140 tests, 0 failures.
- **Local reports:** `app/build/reports/tests/testDebugUnitTest/index.html`, or under
  `%TEMP%/pamn-build/app/` when the project path is longer than 140 characters.
- **Screenshots:** `docs/screenshots/` *(to be added with the manual tests)*.
