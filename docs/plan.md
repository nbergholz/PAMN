# Tripping - Technical Specification & Project Plan 🌍

## 1. Executive Summary & Vision
**Tripping** is an Android app built with Jetpack Compose that lets users track, document and share their travels. Users log journeys ("Trips") made of stops ("Places") that appear as color-coded pins on an interactive world map. A messenger-style social feed shows the trips of friends in chronological order.

### Core Objectives
*   **Intuitive Map Logging:** Easy pin placement, smooth zooming and panning, and a clear hierarchy between trips and their stops.
*   **Social Messenger Feed:** A chronological, chat-bubble feed with the trips of followed users and the user's own trips.
*   **Global Privacy Control:** One account-wide public/private switch in Settings instead of a setting per trip. Private profiles are only visible to their followers, and new followers must be approved through follow requests.
*   **Push Notifications:** Lock-screen notifications when a followed user publishes a trip or stop, when someone sends a follow request, and when someone likes one of the user's trips, all within the free Firebase Spark plan (section 5.7).
*   **High Performance:** Optimized for low-end devices through photo compression, lazy loading, pin clustering and limited Firestore queries.
*   **Accessibility:** **WCAG 2.1 Level AA** (color contrast, touch target sizes, TalkBack support).

---

## 2. Technical Architecture & Tech Stack
The app follows **Model–View–ViewModel (MVVM)** with Unidirectional Data Flow (UDF):

*   **Model (Data Layer):** Data classes (`User`, `Trip`, `TripPlace`, …) and services behind small interfaces in `data/remote/` (Firestore, Firebase Auth, OSM services, push). There is no separate domain layer.
*   **View (UI Layer, Jetpack Compose):** Stateless composables that receive state and forward user interactions as events. Views contain no business logic and no database or network calls.
*   **ViewModel (Presentation Layer):** Holds the UI state in one `StateFlow`, exposes intent-style functions and runs asynchronous work in `viewModelScope`.

### 2.1. Tech Stack & Libraries
*   **UI Framework:** Jetpack Compose (Material 3)
*   **Navigation:** Navigation Compose (single activity)
*   **Asynchronous Programming:** Kotlin Coroutines & Flow (`StateFlow`)
*   **Dependency Injection:** none. ViewModels take their data sources (`AppDataRepository`, `AuthRepository`, `PlaceGeocoder`, `PlaceSearch`, `PushNotifier`, `ActivityRepository`) as constructor parameters with the real implementations as defaults, so tests can pass fakes.
*   **Backend & Database** (Firebase project `tripping-a4ced`, free **Spark** plan):
    *   *Firebase Authentication:* e-mail/password login and password reset.
    *   *Cloud Firestore:* users, trips with their stops, the social graph, notifications, and the photos themselves (compressed JPEGs stored as blobs). Cloud Storage is not used.
    *   *Firebase Crashlytics:* crash reports from release builds (debug builds report nothing); the Gradle plugin uploads R8's mapping file with each release build.
    *   *No Cloud Functions,* because they need the paid Blaze plan. Push messages are sent by a free Cloudflare Worker instead (section 5.7).
*   **Notifications:** Firebase Cloud Messaging (`firebase-messaging`) plus the Cloudflare Worker in `notify-worker/` (TypeScript, deployed with Wrangler). The app shows the messages with `NotificationCompat`, with one channel per type.
*   **Maps & Location:**
    *   *Map Rendering:* **MapLibre Native Android** with **OpenFreeMap** vector tiles (style "Liberty"): free, no API key, no registration. Labels are in English (`name:en`, else Latin script, else local name) and shop/restaurant icons are hidden. Visible attribution: "© OpenFreeMap © OpenMapTiles © OpenStreetMap".
    *   *Reverse Geocoding:* **Nominatim** (OpenStreetMap) for the name of a long-pressed or picked point; its `zoom` parameter returns the town level.
    *   *Text Search:* **Photon** (`photon.komoot.io`, OSM-based, no key), because Nominatim's usage policy forbids autocomplete. The app waits for a 350 ms pause in typing and biases results towards the visible map.
*   **Image Loading:** Coil with disk and memory caching.

### 2.2. Package Structure
```text
com.ulpgc.tripping
├── MainActivity.kt, PamnApp.kt   # Single activity, NavHost, routes, bottom bar
├── data
│   ├── local          # OnboardingStore (SharedPreferences: tour already seen)
│   ├── model          # UI/data models (User, Trip, TripPlace, MapSelection, AppUiState, Activity, auth form errors)
│   ├── remote         # Service interfaces + implementations: AppDataRepository (Firestore, photo blobs),
│   │                  # AuthRepository (Firebase Auth), PhotoCompressor, Nominatim, Photon, CurrentLocation,
│   │                  # PushNotifier (notify Worker), DeviceTokens (FCM), ActivityRepository
│   └── PreviewData.kt # Demo data for @Previews only
├── notifications      # FirebaseMessagingService, channels, showing pushes, deep-link targets
└── ui
    ├── components     # Avatar, TripCard, TripRow, TripMapView, UserRow, AuthFields, DataState,
    │                  # LoadMoreFooter, ExitAppDialog, ConfirmDialog
    ├── screens        # Onboarding, Login, Register, Explore, Map, AddEntry, TripDetail, EditTrip, Profile,
    │                  # Settings, Activity
    ├── theme          # Color.kt, Theme.kt, Type.kt
    └── viewmodel      # AppViewModel, AuthViewModel
```

Outside the app: `notify-worker/` (push Worker), `firebase/` (Firestore security rules and their tests) and `docs/` (data model, testing, report draft). CI: `.github/workflows/android-tests.yml` runs the unit tests and Android Lint on GitHub Actions.

---

## 3. Design System & Accessibility (WCAG Level AA)

### 3.1. Color Palette (`ui/theme/Color.kt`)
Derived from the brand logo. Orange is the main brand color, split into two tones for accessibility:
*   **Primary (`OrangeDark`):** `#A8461C` – Buttons and primary CTAs (with white text), active bottom navigation item, links, accent text and icons.
*   **Brand Orange (`Orange`):** `#DB6637` – Graphics only, never for text: map pins, logo, illustrations, avatars.
*   **Primary Container (`OrangeContainer`):** `#F9DFD0` – Light orange tint for chips and the selected-tab indicator pill.
*   **Text (`Navy`):** `#243A4F` – Main text and outlines.
*   **Secondary (`SteelBlue`):** `#688DAA` – Secondary accents, tags.
*   **Tertiary (`Amber`):** `#EFA741` – Highlights, badges.
*   **Muted Text (`TextMuted`):** `#566470` – Secondary text, hints, unselected icons.
*   **Error (`Maroon`):** `#A6484F` – Error messages and destructive actions (the pins keep the logo's `#B0545B`).
*   **Outline (`OutlineStrong`):** `#867D6C` – Borders of text fields, switches and page dots (3:1 or more). Dividers and decorative frames use the light `OutlineWarm` (`#D9D1BF`, `outlineVariant`).
*   **Background / Surface (`Cream`):** `#F5EFDF` – Default screen background.
*   **Cards (`WarmWhite`):** `#FFFCF4` – Cards, bottom sheets, chat bubbles, dialogs.
*   **Dark Theme:** Navy surfaces (`#1A2634` / `#213143`) with `Amber` as primary and cream text.

*Note:* An alternative palette (`NavyBlue`, `TerracottaOrange`, `MustardYellow`, `SlateBlue`, `CreamBackground`, `WhiteSurface`) is kept in `Color.kt` but is not applied.

### 3.2. WCAG 2.1 Level AA Compliance Rules
*   **Contrast Ratios:**
    *   Normal text (< 18pt) needs a contrast ratio of at least **4.5:1** against its background.
    *   Non-text graphics (icons, pins, outlines of controls) need at least **3:1**.
    *   *Verified Pairings:* `Navy` on `Cream` **10.2:1** · White on `OrangeDark` **5.9:1** · `OrangeDark` on `Cream` **5.1:1** · `OrangeDark` on `OrangeContainer` **4.6:1** · `TextMuted` on `Cream` **5.3:1** · `Maroon` on `Cream` **5.0:1** · `Amber` on dark background `#1A2634` **7.5:1** · Snackbar "Undo": `Amber` on `Navy` **5.7:1** (light theme), `OrangeDark` on `Cream` **5.1:1** (dark theme) · Field borders: `OutlineStrong` on `Cream` **3.5:1**, dark `#7A8DA1` on `#1A2634` **4.5:1**.
    *   *Warning Pairings:* The brand `Orange` (`#DB6637`) fails for text in every combination: white on it **3.5:1**, `Navy` on it **3.3:1**, it on `Cream` **3.1:1**. Use it only for graphics (≥ 3:1 on `Cream`) and use `OrangeDark` for anything with text.
*   **Touch Targets:** All interactive elements (pins, nav items, icons, buttons) have a touch target of at least **48dp x 48dp** (`Modifier.minimumInteractiveComponentSize()`).
*   **Screen Readers (TalkBack):** Every meaningful `Icon` and `Image` has a clear `contentDescription`; decorative elements (and the avatar initial) are hidden. Screen and section titles are headings, form results are live regions, and a row with a switch is one toggleable element.
*   **Map:** the pins are drawn by MapLibre, where TalkBack cannot reach them. The map view therefore describes itself ("Map with 6 pins of 2 trips") and offers every trip as an accessibility action ("Show trip …"), which does the same as a tap on its first pin.
*   **Large Fonts:** every screen works at 200 % system font size; long texts shorten with an ellipsis. Text inside fixed-size circles (avatar initial, badge count) keeps its size.
*   **Color Independence:** A selected trip on the map is not shown by color alone: its pins also grow and get a halo.

---

## 4. Data Model (Cloud Firestore)

The full field list, the queries and their reasons are in [docs/data-model.md](data-model.md). In short:

| Collection | Content |
|------------|---------|
| `users/{uid}` | Profile (`username`, `realname`, `email`, `is_private`, photo blob), followers, following and pending follow requests as **id arrays** |
| `usernames/{username}` | Atomic username claim, written in the same transaction that creates the profile |
| `trips/{tripId}` | Trip (`name`, `author_id`, `pin_color`, `created_at`, `liked_by`) with an **ordered `places` array** of stops and the photo blobs |
| `user_private/{uid}` | FCM tokens and notification preferences, readable only by the user |
| `users/{uid}/notifications/{id}` | Activity entries, written only by the notify Worker |

*   Stops are an array inside the trip instead of a subcollection: a trip is one read, and the map selects stops by index.
*   Every change to an existing document runs in a transaction, so changes from other devices are never lost; snapshot listeners keep the own profile and the feed live.
*   The feed and profile queries need the composite index `trips (author_id ASC, created_at DESC)`, created in the Firebase console.

---

## 5. Feature & Screen Specifications

### 5.1. Onboarding & Authentication Flow
1.  **Start Destination:** Firebase Auth keeps the session.
    *   Logged in → **Map**.
    *   First launch on this device → **Onboarding tour**. The "tour seen" flag lives in SharedPreferences (`data/local/OnboardingStore`) and is also set as soon as anybody signs in on the device.
    *   Otherwise → **Login**.
2.  **Onboarding Tour (`OnboardingScreen`):** six swipeable pages with real screenshots (`res/drawable-nodpi/onboarding_*.webp`): welcome, map, adding stops, friends feed, privacy and notifications. "Skip" sits top right; the last page (notifications) has a "Turn on notifications" button below its text (replaced by "Notifications are on" once they are allowed) and offers "Create account" and "I already have an account". Settings → Account → "Show app tour" opens it again.
3.  **Register Screen:**
    *   **Fields:** Name and surname (one field), Username, E-Mail, Password, Repeat Password.
    *   **Validation:** required fields, username without spaces, valid e-mail format, matching passwords with at least 8 characters, unique username. The username is claimed in `usernames/{username}` inside the same transaction that writes `users/{uid}`.
    *   **Actions:** "Create Account", "Already have an account? Log in".
4.  **Login Screen:**
    *   **Fields:** E-Mail or Username, Password. A username is resolved to its e-mail with a query on `users`, then `signInWithEmailAndPassword` is called.
    *   **Actions:** "Log in", "Forgot password?" (sends the Firebase reset e-mail to the typed e-mail or username), "Don't have an account? Register".

### 5.2. Global Bottom Navigation Bar
Visible on the three main screens. Always shows **icon** and **label**; the selected tab gets an `OrangeContainer` pill with `OrangeDark` icon and text.
*   **Left Tab:** `Icons.Filled.Groups` | `"Friends"`.
*   **Center Tab (start destination):** `Icons.Filled.Public` | `"Map"`.
*   **Right Tab:** the user's circular photo (`Avatar`, falling back to their initial) | `"Profile"`.

### 5.3. Main Page (Center Tab: `"Map"`)
*   **Map:** OpenFreeMap "Liberty" with English labels and commercial POI icons hidden; smooth zooming and panning, pins anchored to exact coordinates. Pins shrink when zoomed out.
*   **Pins:** every stop of the user's trips is a pin in its trip's color. Regions and countries get a round pin with a ring, and selecting them frames the whole area. Nearby pins are grouped into numbered cluster bubbles.
*   **Interactions (`MapSelection`):**
    *   **First tap on a pin:** all pins of that trip grow and get a halo, pins of other trips fade to 50 % opacity. A bottom sheet shows the trip name, dates, the photos and texts of its stops and an **"Add location to this trip"** button.
    *   **Tap on a pin of the highlighted trip:** the camera centers on it and the sheet shows that stop only: place name, date, photos and text.
    *   **Long press on the map:** a navy preview pin appears, reverse geocoding suggests a place name, and a sheet ("New entry here?") offers "Add entry here", which opens the creation menu with coordinates and name pre-filled.
*   **Floating Action Button (`+`):** bottom right, above the navbar. Opens the creation menu (full-screen route `add`).
*   **My location button:** above the zoom buttons. The location permission is never asked when the map opens; the first tap explains why it is needed ("only to center the map, not saved or shared") and then shows the system dialog (precise or approximate). If the permission was denied for good, the button offers to open the app's system settings instead. With the permission already granted, the map opens at the user's position.

### 5.4. Add Trip / Entry Menu (Creation Flow)
*   **Mode Selection:**
    *   *New Trip:* trip name (required) and pin color from an accessible palette of 8 colors. A new trip is always created together with its first stop. Dates belong to the stops; a trip's date range comes from them.
    *   *Existing Trip:* dropdown with the user's trips ("Add location to this trip" preselects one).
*   **Adding the Stop:**
    *   **Location:** "Search or pick on map" opens a full-screen map with a search bar (Photon, search-as-you-type) and a fixed center pin; a long-pressed location can also be confirmed. Without a spot yet, the map opens at the user's position when the location permission is already granted (it is not asked for here), else on all trip pins; a position that arrives late is ignored once the user has moved the map or chosen a search result. The position is marked with the same blue dot as on the main map. The place name is suggested (search result or reverse geocoding) and stays editable.
        *   *Towns and spots:* the map moves there and the pin can be refined before confirming.
        *   *Regions and countries* (e.g. "Sweden", "Andalusia", "Gran Canaria"): chosen as a whole and stored with their kind and bounds (no outlines are drawn).
    *   **Date:** date picker (default: today).
    *   **Photos:** system photo picker (`PickMultipleVisualMedia`) for several photos; each photo can have its own caption.
    *   **Description:** multi-line text about the stop.
    *   **Save:** compresses the photos, writes the trip to Firestore with the photos as blobs, shows the new pin on the map and notifies followers (section 5.7). A snackbar confirms it (`Trip "Iceland" saved` / `Stop added to "Iceland"`) and offers **"Add another stop"**, which opens the creation menu with that trip preselected. Visibility is not copied onto the trip; it is checked against the author's `is_private` and follower list.

### 5.5. Friends / Feed (Left Tab: `"Friends"`)
*   **Search Bar** (`"Search user or location"`): while the user types, the feed shows a "People" section with matching usernames followed by matching trips. Both are server-side, case-sensitive prefix searches on `username` and trip `name`.
*   **Messenger-Style Feed (`LazyColumn`):**
    *   Shows trips whose author is the user or someone they follow. Private profiles only appear after an accepted follow request, so no extra visibility filter is needed.
    *   Sorted by `created_at`, newest first, loaded in pages of 20 with a "Load more trips" footer and kept live with snapshot listeners.
    *   **Other users' trips:** left-aligned with the author's avatar beside the bubble, pointed chat corner next to the avatar, `WarmWhite` background; shows username, trip name, 1–2 preview photos, a 2–3 line text snippet and the time.
    *   **Own trips:** right-aligned with the own avatar on the right, mirrored corner, tinted `tertiaryContainer` background.
    *   **Likes:** every bubble has a heart button with the like count.
*   **Trip Detail Screen:** opened by tapping a bubble. Shows every stop with its date, text and photo gallery. Own trips can be edited (rename, dates, add or remove stops and photos) or deleted on the Edit Trip screen; every destructive action asks for confirmation.
*   **Undo after removals:** deleting a trip, removing the profile photo and declining a follow request take effect on screen at once and show a snackbar with **"Undo"**. The change is only written to Firestore once the snackbar is gone (timeout or swipe), when another removal replaces it, at logout or when the app closes; "Undo" therefore just restores the local state.

### 5.6. Profile Page (Right Tab: `"Profile"`)
*   **Top Bar:** `@username`, the **Activity bell** with unread badge (own profile, section 5.7) and the **Settings gear**.
*   **Profile Header:**
    *   Left: circular profile picture; tapping it enlarges the photo.
    *   Right: full name above three stat columns: **Trips** | **Followers** | **Following**. Followers and Following open a dialog listing those users; tapping a user opens their profile.
    *   *Other users' profiles:* public profiles show everything to everyone. Private profiles show stats, follower lists and trips only to accepted followers; everyone else sees a lock notice.
    *   *Follow button:* `"Follow"`, `"Unfollow"` or `"Requested"`. On a private profile, `"Follow"` sends a follow request and tapping `"Requested"` withdraws it.
    *   *Follow requests banner* (own private profile): shows the number of pending requests and opens a list where each can be accepted or declined.
*   **Trip List (`LazyColumn`):** the user's trips below a divider, in pages of 20. Each row shows the trip name with a dot in its pin color and a preview photo; tapping it opens the trip detail screen.
*   **Settings Screen:**
    *   **Profile:** choose, change or remove the profile photo; edit username (unique) and e-mail (asks for the current password and updates Firebase Auth first).
    *   **Password:** current password, new password (min. 8 characters, as at registration) and confirmation.
    *   **Private Profile:** one switch for the whole account. *Public:* anyone can see trips and follow immediately. *Private:* only followers see trips, stats and follower lists, and new followers must send a request. Switching back to public accepts every pending request.
    *   **Notifications:** one switch per type ("New trips from people you follow", "Follow requests", "Likes"), stored in `user_private/{uid}.notification_prefs`; a missing switch counts as on. While the phone does not allow Tripping's notifications, a notice above the switches says so and offers "Turn on" (section 5.7).
    *   **Language:** "English (EN-us)" (default) or "Español (ES-es)", each named in its own language. The app starts in English, also on a Spanish phone, until Spanish is chosen. Android 13+ stores the choice as the system's per-app language (`LocaleManager`, listed under the system's app settings via `res/xml/locales_config.xml`); Android 12 and older keep it in SharedPreferences. `withAppLanguage()` in `attachBaseContext` applies it, or English when nothing is chosen (`data/local/LanguageStore.kt`).
    *   **Account:** "Show app tour", "Log out" and "Delete account". Deleting asks for the password in a dialog, then removes the user's trips, likes, follows, follow requests, activity list, private data, username and profile, and finally the Firebase Auth account ([docs/data-model.md](data-model.md), "Deleting an account").

### 5.7. Notifications (Push & In-App Activity)
Real-time push through **Firebase Cloud Messaging** and a free **Cloudflare Worker** (`notify-worker/`). Sending an FCM message needs the project's service account key, which must never ship in the APK, and Cloud Functions need the paid Blaze plan; the Worker holds the key as a secret instead. Details of the Worker (API, checks, duplicate protection, limits) are in [notify-worker/README.md](../notify-worker/README.md).

**Triggers** (never for the user's own actions):
| Type | Event | Recipient |
|------|-------|-----------|
| `NEW_TRIP` | A followed user publishes a new trip | All followers |
| `NEW_STOP` | A followed user adds a stop with "Add location to this trip" | All followers |
| `FOLLOW_REQUEST` | Someone requests to follow a private profile | Owner of the profile |
| `LIKE` | Someone likes one of the user's trips | Owner of the trip |

**Flow:**
1.  The app saves the change to Firestore and, on success, calls the Worker with the user's Firebase ID token, reporting only *what happened*.
2.  The Worker verifies the token, checks in Firestore that the event really happened and finds the recipients itself.
3.  It writes an entry into each recipient's `users/{uid}/notifications`, skips the push for recipients who turned that type off, and sends a data message to each of their devices.
4.  The app (`TrippingMessagingService`) shows the notification. Likes on the same trip, and new trips and stops of the same trip, share a tag, so a new one replaces the previous one.

**Where a notification leads:**
*   `NEW_TRIP`, `NEW_STOP`, `LIKE` → **Trip Detail Screen** of that trip.
*   `FOLLOW_REQUEST` → **Follow requests list** of the own profile.
*   If the user is logged out, the app shows Login first and then continues to the target.

**In-app activity list:** the bell on the own profile opens the "Activity" screen. It lists `users/{uid}/notifications` of the last 30 days, newest first. Likes and new stops of the same trip are grouped into one row, e.g. "anna and 2 others liked *Gran Canaria 2026*" or "tom added 3 stops to *Iceland*" (`groupActivity` in `data/model/Activity.kt`). Follow requests can be accepted or declined in the row. A row is marked as read when it is used; a check mark marks all as read. Tapping the actor's avatar opens their profile.

**Android details:**
*   **Permission:** `POST_NOTIFICATIONS` (Android 13+) is never requested on its own. It is asked with "Turn on notifications" on the last page of the onboarding tour, with "Turn on" in the notice Settings shows while notifications are off on the phone, and when a switch in Settings is turned on. If Android will not show its dialog any more (denied twice), or notifications are switched off in the system, a dialog offers to open the app's notification settings instead.
*   **Channels:** "New trips", "Follow requests" and "Likes", so users can also turn them off in the system settings (API 26+; ignored on API 24–25).
*   **Lock screen:** `VISIBILITY_PRIVATE` with a public version ("New activity in Tripping"), so details are hidden on a locked phone if the system setting asks for it.
*   **Tokens:** the app adds its FCM token to `user_private/{uid}.fcm_tokens` at every session start and token refresh, and deletes it in FCM at logout.
*   **Accessibility:** the bell's `contentDescription` includes the unread count ("Activity, 3 unread"); accept and decline buttons have 48 dp touch targets.
*   **Architecture:** `PushNotifier` and `ActivityRepository` sit behind interfaces in `data/remote/` and are passed to `AppViewModel`, so tests use fakes.

---

## 6. Performance & Low-End Device Optimization
1.  **Client-Side Photo Compression:** before storing, photos are decoded at a reduced sample size, scaled down and compressed to JPEG on `Dispatchers.IO` (`PhotoCompressor`): profile photos to 1080 px at 80 %, trip photos to 900 px at 75 %, since several share one 1 MiB Firestore document.
2.  **Lazy Lists:** feeds, trip lists, user lists and the activity list are `LazyColumn`s with a stable `key` (the trip, user or entry id).
3.  **Map Pins:** each pin bitmap is added once per color and look as a MapLibre style image; all pins are features of one GeoJSON source drawn by a single symbol layer. Nearby pins are clustered.
4.  **Limited Queries & Pagination:** the app never downloads a whole collection. The feed and profile trip lists load pages of 20 with Firestore cursors (`startAfter`); the map loads the newest 100 own trips; the trip count uses a count aggregation.

---

## 7. Implementation Roadmap

*   [x] **Phase 0: Project Setup & Theme** – Compose project, brand palette in `Color.kt` and `Theme.kt`.
*   [x] **Phase 1: Navigation & UI Skeleton** – navigation graph (auth + main), bottom bar with `Friends`, `Map` and `Profile`, WCAG AA contrast check.
*   [x] **Phase 2: Firebase & Authentication** – Auth and Firestore with live sync and transactions; onboarding tour; login with e-mail or username, registration with unique username, password reset.
*   [x] **Phase 3: Map & Trip Creation** – MapLibre with OpenFreeMap; `+` and long-press flows; Photon search including regions and countries, Nominatim reverse geocoding; photo picker with compression; trip and stop selection on the map; pin clustering.
*   [x] **Phase 4: Profile & Settings** – profile header and trip list; followers and following; follow requests for private profiles; Settings (photo, username, e-mail, password, privacy, notifications, app tour, logout); trip detail and Edit Trip screens.
*   [x] **Phase 5: Social Feed** – user and trip search; messenger-style feed with likes; Firestore queries respecting private profiles; pagination.
*   [x] **Phase 5b: Notifications** – FCM and Cloudflare Worker; Activity screen with bell and unread badge; deep links; channels, permission and lock screen visibility; switches in Settings; security rules for `user_private` and `notifications`.
*   [ ] **Phase 6: Accessibility Audit & Performance Profiling**
    *   [x] Accessibility audit of all screens in the emulator: touch targets, labels, contrast, 200 % font size; ten problems fixed (see [docs/pruebas.md](pruebas.md), section 3.1).
    *   [x] TalkBack check of screen changes: screens opened on top of another one now announce their title (pane titles, see [docs/pruebas.md](pruebas.md), section 3.4).
    *   [ ] Full swipe-through with TalkBack, including the map's trip actions (cannot be automated with adb; needs a person).
    *   [x] Memory, frame rates, process death and trim-memory on the emulator with 2 cores (2 GB RAM is not possible with the API 37 image). Found: the release build crashed on start (R8) and every visit to the Map tab keeps about 6 MB of native memory (section 3.4 and bugs 12 and 13 of pruebas.md).
    *   [x] Fix the release crash: R8 now optimizes the whole app instead of only `androidx`, `kotlin` and `kotlinx` (R8's partial mode caused it); smoke test of the release build passed.
    *   [x] Fix the map's native memory growth: the Map tab keeps one map for the whole session (`RetainedTripMap`) instead of one per visit, because MapLibre's Vulkan renderer leaves native memory behind for every destroyed map.
    *   [ ] Measure frame rates again on a real phone with the release build.

---

## 8. Future Work (outside the current scope)

*   **Security rules for `users`, `trips` and `usernames`:** these collections still use Firestore's time-limited test-mode rule; only `user_private` and `users/{uid}/notifications` have real rules. The new rules must let users change only their own uid in other people's `follower_ids`, `following_ids`, `pending_requests` and `liked_by` (also needed by "Delete account"), and must be in place before the test-mode rule expires (see [firebase/README.md](../firebase/README.md)).
