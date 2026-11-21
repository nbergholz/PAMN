# PAMN Final Project: report draft

Work in progress: this document is filled in section by section with the real content of the
project. It is the source draft for the final PDF report (development process, testing,
architecture, …).

---

## 1. Introduction and goals

The final project of Programación de Aplicaciones Móviles Nativas covers the full development cycle
of a native mobile app (Kotlin for Android): design, development, testing and a technical defense,
in teams of two or three students.

**Tripping** is a travel diary and social app: users record trips with their stops (places,
coordinates and, when there are any, photos with captions), share them in a social feed with the
people who follow them, and others can like them. Photos are stored in Firestore as document blobs
(Cloud Storage is not used, so no paid Firebase plan is needed).

Team goals: show knowledge of the full development cycle, justify technical decisions and pass a
solid technical defense with documented tests, architecture and process.

## 2. Requirements analysis

**Implemented functional requirements:**

- Sign-up, login and logout; remembered session (Firebase Auth).
- Social feed with the user's own trips and those of followed profiles, loaded page by page.
- Prefix search for people and for trips.
- Own and other users' profiles, with privacy through follow requests.
- Create a trip (with its first stop), add stops to existing trips, edit name, stops and photos.
- Delete trips (with undo).
- Likes that notify the author.
- Push notifications (FCM + Cloudflare Worker) and an in-app activity screen.
- Map with MapLibre/OpenFreeMap, trip pins, stop selection, clustering of nearby pins.
- Profile and trip photos (compressed, stored as blobs).
- Welcome tour on first launch, which can be replayed from Settings.

**Non-functional requirements:**

- Performance on low-end devices: lazy lists, no heavy work on the main thread.
- Accessibility: contrast, touch targets ≥ 48 dp, content descriptions.
- Privacy of location data; no Cloud Storage (a justified design decision).

## 3. User interface and experience design

- Initial prototypes were designed and then revised (top bars, pin clustering, clearer UX flows,
  notifications).
- The trip detail and the map were tuned for smooth navigation (reverse geocoding, place search
  biased to the visible map area, etc.).
- The pin color reflects the color chosen for the trip (`pinColorHex`).

## 4. App architecture

Pattern: **MVVM** with a single UI `StateFlow` per ViewModel and intent-style functions.

```
┌──────────────────────── UI (Compose) ────────────────────────┐
│  screens / components (stateless)                            │
│        │ intents                      ▲ state                │
│        ▼                              │                      │
│  ┌────────────┐  updates   ┌──────────┴──────────┐           │
│  │ ViewModels │ ─────────▶ │ StateFlow (UI state)│           │
│  └─────┬──────┘            └─────────────────────┘           │
└────────┼─────────────────────────────────────────────────────┘
         ▼
  repositories (interfaces) → Firebase Auth + Firestore (remote)
```

Implementation: `ui/viewmodel/` (business logic, tested on the JVM with fakes), `ui/screens/` and
`ui/components/` (composables without logic), `data/remote/` (interfaces with fakes for tests).

## 5. Data management and persistence

- Data model implemented in Firestore (see [data-model.md](data-model.md)): users,
  follows and follow requests, trips with `places` (array) and `photo_blobs`, `user_private`,
  `users/{uid}/notifications`.
- Atomic writes: follows in a batch; trip edits through a transaction over the latest stored copy
  (so likes from other devices are not overwritten).
- Photos: draft photos (local URIs) are turned into blobs before saving; a local URI is never
  stored.
- Pagination: queries with `limit` + cursor; the feed never downloads whole collections.

## 6. Development and implementation

- Asynchronous programming: `suspend` + coroutines (`viewModelScope`), reactive `StateFlow`,
  Firestore transactions, push with FCM.
- MapLibre (MapLibre Android + OpenFreeMap tiles), place search (Photon), reverse geocoding
  (Nominatim), geocoding in the background.
- Photo compression (`PhotoCompressor`).

## 7. Testing and validation

Details in [testing.md](testing.md): automated tests (140, 0 failures, with CI), manual cases with
precondition / action / expected and actual result, bugs found and fixes, devices and evidence. In
progress: the table of manual cases with the results obtained in the emulator.

## 8. Development process and project management

- Git Flow + GitHub pull request workflow; Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`,
  `chore:`).
- Nothing is committed directly to `main` or `develop`.
- CI with GitHub Actions over the JVM suite (Java 17, SDK `platforms;android-37.0`).
- Branches: `feature/*`, `release/*`, `hotfix/*`.

## 9. Use of generative AI

AI assistance (language models) was used during development for: writing unit tests, reviewing
documentation, help with debugging and drafting text. The integration and verification of the
final code was done by the team, and this report was written from real project information.

## 10. Conclusions and future work

- Full cycle completed: design → implementation → testing → documentation → defense.
- Open: final PDF report, screenshots as evidence, an identifiable version (tag), a language
  selector.

## Sources consulted

- Official assignment of the PAMN final project.
- Official documentation: Android Developers, Firebase (Auth/Firestore), MapLibre, Photon, Nominatim.
- Internal repository documents: [PLAN.md](../PLAN.md), [README.md](../README.md),
  [AGENTS.md](../AGENTS.md), [data-model.md](data-model.md),
  [notify-worker/README.md](../notify-worker/README.md), [testing.md](testing.md).
