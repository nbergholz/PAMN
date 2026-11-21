# Tripping - Technical Specification & Project Plan 🌍

## 1. Executive Summary & Vision
**Tripping** is an Android mobile application built with Jetpack Compose that enables users to track, document, and share their travels[cite: 1]. Users log journeys ("Trips") consisting of specific stops/locations ("Entries") displayed as color-coded pins on an interactive world map[cite: 1, 2]. A unique messenger-style social feed allows users to experience their friends' travels chronologically[cite: 2].

### Core Objectives
*   **Intuitive Map Logging:** Seamless pin placement, smooth zooming/panning, and clear visual hierarchy between overarching Trips and individual Entries.
*   **Social Messenger Feed:** A chronological, chat-bubble-inspired feed displaying updates from followed users and the user's own posts[cite: 2].
*   **Global Privacy Control:** Simple, account-wide public/private switch managed centrally in the user settings rather than per individual trip. Private profiles are only visible to their followers, and new followers must be approved via follow requests.
*   **Push Notifications:** Lock-screen notifications when a followed user publishes a trip or stop, when someone sends a follow request, and when someone likes one of the user's trips. Must stay within the free Firebase Spark plan (no credit card), see section 5.7.
*   **High Performance:** Optimized for lower-end devices through image compression, lazy loading, map marker clustering/culling, and efficient Firestore queries.
*   **Accessibility:** Strict adherence to **WCAG 2.1 Level AA** standards (color contrast, touch target sizes, TalkBack support).

---

## 2. Technical Architecture & Tech Stack
The project is initialized in Android Studio and strictly follows the **Model–View–ViewModel (MVVM)** architectural pattern combined with **Clean Architecture** and Unidirectional Data Flow (UDF):

*   **Model (Data & Domain Layers):** Represents the single source of truth, business logic, and data structures (`User`, `Trip`, `Entry`). Repositories manage data operations between Firebase (Firestore, Auth)[cite: 3] and the ViewModels.
*   **View (UI Layer - Jetpack Compose):** Stateless Composable screens and UI components that observe state changes from the ViewModel and forward user interactions as events. Views never contain business logic or direct database calls[cite: 3].
*   **ViewModel (Presentation Layer):** Acts as the bridge between Model and View. It holds and exposes UI state via Kotlin `StateFlow`, handles UI-related logic, and executes asynchronous data operations using `viewModelScope` coroutines.

### 2.1. Tech Stack & Libraries
*   **UI Framework:** Jetpack Compose (Material 3)
*   **Navigation:** Jetpack Navigation Compose (Single-Activity Architecture)
*   **Asynchronous Programming:** Kotlin Coroutines & Flow (`StateFlow`, `SharedFlow`)
*   **Dependency Injection:** Dagger Hilt (recommended for managing Firebase & Repository instances). *Current:* no DI library; ViewModels take their data sources (`AppDataRepository`, `AuthRepository`, `PlaceGeocoder`, `PlaceSearch`, `PushNotifier`, `ActivityRepository`) as constructor parameters with the Firebase / OSM implementations as defaults, so tests can pass fakes.
*   **Backend & Database:**
    *   *Firebase Authentication:* Email/Password authentication & password reset[cite: 3].
    *   *Firebase Cloud Firestore:* NoSQL document database for Users, Trips, Entries, and Social Graphs[cite: 3].
    *   *Firebase Cloud Storage:* Hosting compressed user-uploaded images (Entries & Profile Pictures). *(Current: not used. Photos are compressed (`PhotoCompressor`) and stored as blobs in Firestore.)*
    *   *Current:* Auth and Firestore are connected (Firebase BoM, `google-services` plugin, `app/google-services.json`, project `tripping-a4ced`). The implemented collections and queries are summarised in `README.md` ("Backend and data model").
    *   *No Cloud Functions:* the project stays on the free **Spark** plan (Cloud Functions need the Blaze plan with a credit card). Server-side work such as sending push messages therefore needs another free host, see section 5.7.
*   **Notifications:** Android `NotificationCompat` with one channel per notification type. Delivery either by **WorkManager** polling (`androidx.work`, Option A) or by **Firebase Cloud Messaging** (`firebase-messaging`) plus a free serverless function, e.g. Cloudflare Workers (Option B). See section 5.7. *(Current: Option B, `firebase-messaging` plus the Cloudflare Worker in `notify-worker/` (TypeScript, deployed with Wrangler); WorkManager is not used.)*
*   **Maps & Location:**
    *   *Map Rendering:* **MapLibre Native Android** (`org.maplibre.gl:android-sdk`) with **OpenFreeMap** vector tiles (style "Liberty") – free, no API key, no registration. Labels are switched to English (`name:en`, else Latin script, else local name); shop/restaurant icons are hidden. Visible attribution: "© OpenFreeMap © OpenMapTiles © OpenStreetMap". *(Replaced osmdroid with raster OSM tiles, whose labels are baked into the images in the local language and script.)*
    *   *Geocoding / Location Search:* Nominatim API (OpenStreetMap - free). Nominatim for reverse geocoding (long press and "Pick on map"; its `zoom` parameter returns the town level). **Photon** (`photon.komoot.io`, free, OSM-based, no key) for the text search, because Nominatim's usage policy forbids autocomplete. The app waits for a 350 ms pause in typing and biases results towards the visible map.
*   **Image Loading:** Coil (`io.coil-kt:coil-compose`) with disk and memory caching enabled.

### 2.2. Package Structure
Target structure:
```text
com.ulpgc.tripping
├── data
│   ├── model          # Firestore DTOs (UserDto, TripDto, EntryDto)
│   ├── repository     # Implementations of repositories (Auth, Trip, User, Feed)
│   └── remote         # Firebase data sources & Geocoding API service
├── domain
│   ├── model          # Clean domain models (User, FollowRequest, Trip, Entry, PinColor)
│   ├── repository     # Repository interfaces
│   └── usecase        # Business logic (e.g., CreateTripWithEntryUseCase, ValidateUsernameUseCase)
├── ui
│   ├── components     # Reusable UI (BottomNavBar, ChatBubbleCard, TripPin, CustomTextField)
│   ├── navigation     # NavGraph, Screen routes
│   ├── screens
│   │   ├── onboarding # Onboarding & Auth screens (Login, Register, ForgotPassword)
│   │   ├── map        # Main Map screen, Add Trip/Entry BottomSheets, Trip/Entry Detail sheets
│   │   ├── explore    # Messenger-style Feed & Search screen
│   │   └── profile    # Profile screen, Follower/Following lists, Follow requests, Settings
│   └── theme          # Color.kt, Theme.kt, Type.kt
└── util               # Constants, ImageCompressor, NetworkResult, UiText
```

*Current structure:* there is no `domain` layer, repository or `util` package yet. The routes and the bottom bar live in `PamnApp.kt` instead of `ui/navigation`, and all screens sit directly in `ui/screens`.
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

---

## 3. Design System & Accessibility (WCAG Level AA)

### 3.1. Color Palette (`ui/theme/Color.kt`)
Derived from the official brand logo[cite: 1]. Orange is the main brand color, split into two tones for accessibility:
*   **Primary (`OrangeDark`):** `#A8461C` – Buttons and primary CTAs (with white text), active bottom navigation item, links, accent text and icons.
*   **Brand Orange (`Orange`):** `#DB6637` – Graphics only, never for text: map pins, logo, illustrations, avatars.
*   **Primary Container (`OrangeContainer`):** `#F9DFD0` – Light orange tint for chips and the selected-tab indicator pill.
*   **Text (`Navy`):** `#243A4F` – Main text and outlines[cite: 1].
*   **Secondary (`SteelBlue`):** `#688DAA` – Secondary accents, tags[cite: 1].
*   **Tertiary (`Amber`):** `#EFA741` – Highlights, badges[cite: 1].
*   **Muted Text (`TextMuted`):** `#5E6C79` – Secondary text, hints, unselected icons.
*   **Error (`Maroon`):** `#B0545B` – Error messages and destructive actions.
*   **Background / Surface (`Cream`):** `#F5EFDF` – Default screen background[cite: 1].
*   **Cards (`WarmWhite`):** `#FFFCF4` – Cards, bottom sheets, chat bubbles, dialogs.
*   **Dark Theme:** Navy surfaces (`#1A2634` / `#213143`) with `Amber` as primary and cream text.

*Note:* An alternative palette (`NavyBlue`, `TerracottaOrange`, `MustardYellow`, `SlateBlue`, `CreamBackground`, `WhiteSurface`) is kept in `Color.kt` but is not applied.

### 3.2. WCAG 2.1 Level AA Compliance Rules
*   **Contrast Ratios:**
    *   Normal text (< 18pt) must have a contrast ratio of at least **4.5:1** against its background.
    *   Non-text graphics (icons, pins, outlines of controls) need at least **3:1**.
    *   *Verified Pairings:* `Navy` on `Cream` **10.2:1** · White on `OrangeDark` **5.9:1** · `OrangeDark` on `Cream` **5.1:1** · `OrangeDark` on `OrangeContainer` **4.6:1** · `TextMuted` on `Cream` **4.7:1** · `Amber` on dark background `#1A2634` **7.5:1**.
    *   *Warning Pairings:* The brand `Orange` (`#DB6637`) fails for text in every combination: white on it **3.5:1**, `Navy` on it **3.3:1**, it on `Cream` **3.1:1**. Use it only for graphics (≥ 3:1 on `Cream`) and use `OrangeDark` for anything with text.
*   **Touch Targets:** All interactive elements (pins, nav items, gear icon, buttons) must have a minimum touch target of **48dp x 48dp** (`Modifier.minimumInteractiveComponentSize()`).
*   **Screen Readers (TalkBack):** Every meaningful `Icon`, `Image`, and custom map pin must provide a clear `contentDescription`. Decorative elements must set `contentDescription = null`.
*   **Color Independence:** Selected trips on the map must not rely *solely* on color changes; they must also change scale (size), elevation, or display an outline/halo ring.

---

## 4. Database Schema (Firebase Cloud Firestore)

> **Current:** the schema below is the original target. The implemented model is summarised in `README.md` and differs in these points:
> *   `users` fields are snake_case (`username`, `realname`, `email`, `avatar_url`, `is_private`, `created_at`); there are no counter fields.
> *   Follows and follow requests are **id arrays on the user document** (`follower_ids`, `following_ids`, `pending_requests`) instead of the `follows` / `followRequests` collections (4.2, 4.3 are not used).
> *   Stops are an **ordered `places` array inside the trip document** instead of an `entries` collection (4.5 is not used); trips use `author_id`, `pin_color`, `created_at` and `liked_by`.
> *   `usernames/{username}` exists as planned and is claimed in the same transaction that creates `users/{uid}`.
> *   4.6 exists as `users/{uid}/notifications` with snake_case fields plus `actor_name`, `trip_name` and `place_name`, so the Activity list needs no extra reads. **Only the notify Worker writes it** (also `NEW_TRIP` / `NEW_STOP` entries, ids `trip_{tripId}` and `stop_{tripId}_{placeIndex}`); the app reads the last 30 days and sets `read`.
> *   4.7 is replaced by one private document `user_private/{uid}` with an `fcm_tokens` array and `notification_prefs` (kept out of `users/{uid}`, which every logged-in user can read).

### 4.1. `users` Collection
Document ID: `uid` (from Firebase Auth)
```json
{
  "uid": "string",
  "firstName": "string",
  "lastName": "string",
  "username": "string (lowercase, indexed, unique)",
  "email": "string",
  "profilePictureUrl": "string | null",
  "isPrivate": "boolean (default: false; true = only followers can see trips, stats and follower lists)",
  "tripCount": 0,
  "followerCount": 0,
  "followingCount": 0,
  "notificationPrefs": {"newTrips": true, "followRequests": true, "likes": true},
  "createdAt": "timestamp"
}
```
*Note on Unique Usernames:* Create a separate lookup collection `usernames/{username}` containing `{"uid": "..."}` to enforce uniqueness atomically via Firestore transactions during registration.

### 4.2. `follows` Collection (Top-level for easy querying)
Document ID: `${followerUid}_${followingUid}`
```json
{
  "followerId": "string",
  "followingId": "string",
  "createdAt": "timestamp"
}
```

### 4.3. `followRequests` Collection (Top-level)
Only used for private profiles. Document ID: `${requesterUid}_${targetUid}`
```json
{
  "requesterId": "string",
  "targetId": "string (owner of the private profile)",
  "createdAt": "timestamp"
}
```
*Lifecycle:*
*   **Follow a public profile:** A `follows` document is created immediately; no request is involved.
*   **Follow a private profile:** A `followRequests` document is created; the button on the target profile shows `"Requested"`.
*   **Cancel:** The requester can withdraw the pending request (deletes the request document).
*   **Accept:** The target deletes the request and a `follows` document is created in the same batch/transaction.
*   **Decline:** The target deletes the request; no `follows` document is created.
*   **Switch from private to public:** All pending requests of that user are accepted automatically.
*   **Unfollow:** Deletes the `follows` document immediately; on a private profile the content is locked again.

### 4.4. `trips` Collection
Document ID: Auto-generated `tripId`
```json
{
  "tripId": "string",
  "ownerId": "string (uid)",
  "ownerUsername": "string (denormalized for feed performance)",
  "ownerProfilePic": "string | null",
  "ownerIsPrivate": "boolean (synced from the user's global isPrivate setting for fast feed filtering)",
  "name": "string",
  "pinColorHex": "string (e.g., #DE6C47)",
  "startDate": "timestamp | null",
  "endDate": "timestamp | null",
  "previewImageUrls": ["string (max 2 URLs for feed/profile preview)"],
  "previewText": "string (snippet from latest/first entry)",
  "entryCount": 0,
  "createdAt": "timestamp",
  "updatedAt": "timestamp (used for chronological feed sorting)"
}
```
*Likes (implemented):* stored as a `liked_by` array of user ids on the trip document, changed inside a Firestore transaction; the count is the array size.

### 4.5. `entries` Collection (Top-level or Subcollection `trips/{tripId}/entries`)
*Recommendation:* Top-level `entries` collection indexed by `tripId` and `ownerId` so all user pins can be loaded on the Main Map with a single query.
```json
{
  "entryId": "string",
  "tripId": "string",
  "ownerId": "string",
  "pinColorHex": "string (denormalized from parent Trip for fast map rendering)",
  "locationName": "string (e.g., 'Paris, France')",
  "latitude": 48.8566,
  "longitude": 2.3522,
  "placeKind": "LOCALITY | REGION | COUNTRY (regions and countries are full places)",
  "bounds": {"north": 0.0, "south": 0.0, "east": 0.0, "west": 0.0} (only for regions and countries),
  "text": "string (description of the place: the default text of an entry)",
  "photos": [{"url": "string", "caption": "string (optional, per photo)"}],
  "createdAt": "timestamp"
}
```

### 4.6. `users/{uid}/notifications` Subcollection
One document per event for the recipient `uid`. Used by the in-app activity list and as the source for push notifications (section 5.7).
```json
{
  "type": "NEW_TRIP | NEW_STOP | FOLLOW_REQUEST | LIKE",
  "actorId": "string (uid of the user who caused the event)",
  "tripId": "string | null",
  "placeIndex": "number | null (only for NEW_STOP)",
  "createdAt": "timestamp",
  "read": false
}
```
*   **Deterministic IDs** prevent duplicates and make undoing easy: `like_${tripId}_${actorId}`, `followRequest_${actorId}`. Unlike or a withdrawn follow request deletes the document.
*   **Likes and follow requests** have exactly one recipient, so the actor's client writes the document (no fan-out needed).
*   **New trips / stops** have many recipients (all followers). Without Cloud Functions they are **not** stored per follower; they are derived with the feed query `trips where ownerId in following and createdAt > lastCheckedAt` (Option A) or sent directly by the serverless function (Option B). Firestore `in` queries take at most 30 values, so the `following` list is queried in chunks.
*   **Security rules:** only the recipient can read, mark as read and delete; others may only create documents with `actorId == request.auth.uid` and never for themselves.
*   **Cleanup:** documents older than 30 days are not loaded (and can be deleted by the client).

### 4.7. `users/{uid}/fcmTokens` Subcollection (Option B only)
Document ID: the FCM registration token of one device.
```json
{
  "token": "string",
  "updatedAt": "timestamp"
}
```
Written on app start and in `FirebaseMessagingService.onNewToken`; deleted on logout and when FCM reports the token as invalid.

---

## 5. Detailed Feature & Screen Specifications

### 5.1. Onboarding & Authentication Flow
1.  **Splash / Session Check:** Check `FirebaseAuth.getInstance().currentUser`. *(Current: Firebase Auth keeps the session, so a logged-in user starts directly on the Map. The "first launch" flag is stored in SharedPreferences (`data/local/OnboardingStore`) instead of DataStore, and is also set once anybody signs in on the device.)*
    *   If logged in -> Navigate directly to **Main Page (Map)**.
    *   If first app launch ever (stored via `DataStorePreferences`) -> Show **Onboarding Screen**.
    *   Otherwise -> Show **Login Screen**.
2.  **Onboarding Screen:** Single clean screen showcasing the logo[cite: 1], a brief value proposition ("Track your journeys. Share your adventures."), and a "Get Started" CTA button leading to Login/Register. *(Current: a six-page swipeable tour (`OnboardingScreen`) with real screenshots of the app in `res/drawable-nodpi/onboarding_*.webp`: welcome, map, adding stops, friends feed, privacy and notifications. "Skip" sits top right; the last page offers "Create account" and "I already have an account". Settings → Account → "Show app tour" opens it again.)*
3.  **Register Screen[cite: 3]:**
    *   **Fields:** Name and surname (one field), Username (live or on-submit uniqueness check), E-Mail, Password, Repeat Password[cite: 3].
    *   **Validation:** Non-empty required fields, username without spaces, valid email format, password match & min length (8 chars), unique username check against Firestore. *(Current: implemented; the username is claimed in `usernames/{username}` inside the same transaction that writes `users/{uid}`.)*
    *   **Actions:** "Create Account" button[cite: 3], "Already have an account? Log in" text link[cite: 3].
4.  **Login Screen[cite: 3]:**
    *   **Fields:** E-Mail OR Username, Password[cite: 3]. *(Note: If user enters a username, the app resolves the e-mail first, then calls `signInWithEmailAndPassword`. Current: the username is resolved with a query on `users`.)*
    *   **Actions:** "Log in" button[cite: 3], "Forgot password?" link (triggers Firebase password reset email dialog)[cite: 3], "Don't have an account? Register" link[cite: 3]. *(Current: "Forgot password?" sends the Firebase reset e-mail to the typed e-mail or username.)*

### 5.2. Global Bottom Navigation Bar
Visible on the 3 main screens[cite: 2]. Always displays both **Icon** and **Label**[cite: 2]. Selected tab receives a highlight background pill (`OrangeContainer` pill with `OrangeDark` icon/text)[cite: 2].
*   **Left Tab:** Icon: Group/People (`Icons.Filled.Groups`) | Label: `"Friends"`[cite: 2].
*   **Center Tab (Default Start Destination):** Icon: Globe (`Icons.Filled.Public`) | Label: `"Map"`[cite: 2].
*   **Right Tab:** Icon: Circular User Profile Picture (fallback to `Icons.Outlined.AccountCircle`) | Label: `"Profile"`[cite: 2].
    *   *Current:* the tab shows the user's circular photo (`Avatar`), falling back to their initial while it loads or when there is none.

### 5.3. Main Page (Center Tab: `"Map"`)
*   **Map Configuration:**
    *   Standard map view showing country names, cities, borders, and geographical features clearly. *Current:* OpenFreeMap "Liberty" (colorful, close to Google Maps) with commercial POI icons hidden and all labels in English.
    *   Smooth 60fps zooming and panning; pins stay anchored to exact `LatLng` coordinates.
*   **Pin Rendering & Hierarchy:**
    *   Every `Entry` of the logged-in user is rendered as a custom map pin colored according to its parent `Trip.pinColorHex`[cite: 2].
*   **Map Interactions & State Machine:**
    *   `MapSelectionState.None`: All pins rendered at standard size (e.g., 36dp).
    *   **1st Tap on a Pin (`MapSelectionState.TripSelected(tripId)`):**
        *   All pins belonging to `tripId` are visually highlighted (scaled up to 48dp, given a glowing border/halo, while pins from other trips fade to 50% opacity).
        *   A **ModalBottomSheet (Trip Overview Sheet)** slides up showing the Trip Name, Date, all photos/texts aggregated from this Trip's entries, and an **"Add Location to this Trip"** button.
    *   **2nd Tap on the SAME Pin (`MapSelectionState.EntrySelected(entryId)`):**
        *   Camera animates/centers slightly on that specific pin.
        *   The BottomSheet transitions to the **Entry Detail View**, displaying the exact location name, timestamp, and only the photos and journal text belonging to that specific pin.
    *   **Long Press on Map:**
        *   Drops a temporary preview pin at the pressed `LatLng`.
        *   Triggers Reverse Geocoding to fetch a suggested place name.
        *   Opens the **Add Trip / Entry Menu** with the coordinates pre-filled and a prompt asking the user to confirm or adjust the suggested location.
        *   *Implemented as:* `MapSelection.NewLocation` shows a navy preview pin and a sheet ("New entry here?") with the suggested name; "Add entry here" opens the menu with coordinates and name pre-filled.
*   **Floating Action Button (`+`):**
    *   Positioned at the bottom right above the navbar[cite: 2].
    *   Opens the **Add Trip / Entry Menu** (implemented as a full-screen route `add`). "Add Location to this Trip" in the trip sheet opens it with that trip preselected.

### 5.4. Add Trip / Entry Menu (Creation Flow)
*   **Step 1: Mode Selection (Segmented Button / Tabs):**
    *   *Option A: "New Trip"* -> User inputs:
        1.  Trip Name (Required)
        2.  Pin Color Picker (Predefined accessible palette of 6–8 distinct colors)
        3.  *(The date belongs to each stop; the trip's date range comes from its stops.)*
        4.  A new trip is always created together with its first Location Entry.
    *   *Option B: "Existing Trip"* -> Dropdown selector listing the user's existing trips.
*   **Step 2: Adding the Location Entry:**
    *   **Location Selection:** "Search or pick on map" opens a full-screen map with a search bar (Photon, search-as-you-type) and a fixed center pin; a long-pressed location can also be confirmed. The place name is suggested (search result or reverse geocoding) and stays editable.
        *   *Towns / spots:* the map moves there and the pin can be refined before confirming.
        *   *Regions and countries* (e.g. "Sweden", "Andalusia", "Gran Canaria"): chosen as a whole. They are stored with `placeKind` and `bounds` (no outlines are drawn); on the main map they get a round pin with a ring and selecting them frames the whole area.
    *   **Date:** Date picker for the stop (default: today).
    *   **Media Upload:** Photo picker (`ActivityResultContracts.PickMultipleVisualMedia`) allowing selection of multiple photos from the device gallery.
    *   **Description:** Multi-line text field for the story/experience at this location – the default text of an entry. Each photo can additionally carry its own optional caption.
    *   **Confirmation:** *(Current: implemented as described below, except that the photos are stored as blobs in the trip document instead of Firebase Storage, and privacy is not copied onto the trip — visibility is checked against the author's `is_private` and follower list.)* Tapping "Save" compresses the images, uploads them to Firebase Storage, writes the Trip/Entry documents to Firestore (automatically inheriting the user's global `isPrivate` setting), and immediately renders the new pin on the map.

### 5.5. Friends / Feed (Left Tab: `"Friends"`)
*   **Top Bar:** Search bar (`"Search user or location"`)[cite: 2] allowing users to find other travelers by username (to follow them) or filter by location.
*   **Messenger-Style Feed (`LazyColumn`)[cite: 2]:**
    *   Queries `trips` where `ownerId` is in the user's `following` list OR `ownerId == currentUserId`. (Private profiles are only in the `following` list after an accepted follow request, so no extra visibility filter is needed.)
    *   Sorted chronologically by `updatedAt` descending (newest at the top). *(Current: sorted by `created_at`, loaded in pages of 20 and kept live with snapshot listeners; the network is queried in chunks of 30 ids.)*
    *   **Chat Bubble Layout[cite: 2]:**
        *   **Other Users' Trips:** Aligned to the **left** (`Alignment.Start`) with the author's avatar beside the bubble, styled with a pointed chat corner next to the avatar, `WarmWhite` background (`surfaceVariant`), showing Avatar, Username, Trip Name, 1–2 preview thumbnail images, a 2–3 line text snippet, and timestamp[cite: 2].
        *   **Own Trips:** Aligned to the **right** (`Alignment.End`) with the own avatar on the right, mirrored chat corner, showing Trip Name, 1–2 preview images, text snippet, and timestamp[cite: 2]. *(Current: own bubbles use the tinted `tertiaryContainer` background.)*
        *   **Likes:** Every bubble has a heart button with the like count; tapping it likes/unlikes the trip.
    *   **Search Results:** While the user types, the feed shows a "People" section (matching usernames) followed by the matching trips.
    *   **Interaction:** Tapping any chat bubble navigates to a **Full Trip Detail Screen** showing all entries, full text and a full-resolution image carousel. *(Current: the detail screen shows every place with its date, text and a photo gallery. Own trips can be edited and deleted on a separate Edit Trip screen.)*

### 5.6. Profile Page (Right Tab: `"Profile"`)
*   **Top Bar:** Displays `@username` and a **Settings Gear Icon** in the top right corner[cite: 2].
*   **Profile Header (Instagram-style)[cite: 2]:**
    *   Left: Circular Profile Picture[cite: 2]. Tapping it enlarges the photo; the photo is chosen, changed or removed in Settings.
    *   Right: Full Name above three stat columns: **Posts (Trips)** | **Followers** | **Following**[cite: 2].
    *   Tapping **Followers** or **Following** opens a list of those users; tapping a user opens their profile. *(Current: shown as a dialog, without Follow/Unfollow buttons in the list.)*
    *   *Viewing Other Users' Profiles:* Respects the target user's global `isPrivate` setting. Public profiles show everything to everyone. Private profiles show stats, follower lists and trips only to accepted followers; everyone else sees a lock notice instead.
    *   *Follow Button (other profiles):* Shows `"Follow"`, `"Unfollow"` or `"Requested"`. On a private profile, `"Follow"` sends a follow request; tapping `"Requested"` withdraws it.
    *   *Follow Requests Banner (own profile, private accounts only):* Shows the number of pending requests and opens a list where each request can be accepted or declined.
*   **Trip List (`LazyColumn`)[cite: 2]:**
    *   Vertical list of the user's trips below a horizontal divider[cite: 2].
    *   Each row displays the **Trip Name** on the left (with a small colored dot indicating the trip's pin color) and a **preview thumbnail square/carousel** on the right[cite: 2].
    *   Tapping a row opens the **Full Trip Detail Screen** (with options to edit or delete the trip/entries).
*   **Settings Screen (via Gear Icon):**
    *   **Profile:** Choose, change or remove the profile photo (photo picker); edit username (must be unique) and e-mail (changing the e-mail asks for the current password and updates Firebase Auth first).
    *   **Password:** Change password (current password, new password with min length, confirmation).
    *   **Private Profile (Global Privacy Setting):** A switch that toggles the entire account between:
        *   *Public* (switch off): Anyone can see trips and profile; anyone can follow immediately.
        *   *Private* (switch on): Only followers can see trips, stats and follower lists; new followers must send a follow request.
        *   Switching back to public accepts every pending follow request automatically.
        *(Target: changing this setting updates `users.isPrivate` and batch-updates `ownerIsPrivate` on the user's `trips` documents. Current: only `users.is_private` is stored; trips carry no copy of it.)*
    *   **Notifications:** One switch per type ("New trips from people you follow", "Follow requests", "Likes"), stored in `users.notificationPrefs` (section 5.7). *(Current: built; stored in `user_private/{uid}.notification_prefs`, a missing switch counts as on.)*
    *   **Account Actions:** "Log Out" button.

### 5.7. Notifications (Push & In-App Activity)
*(Current: built with Option B (flow in `README.md`, "Push notifications"): likes, follow requests, new trips and new stops are pushed, and the Activity screen and the switches in Settings exist.)*

**Triggers** (never for the user's own actions):
| Type | Event | Recipient |
|------|-------|-----------|
| `NEW_TRIP` | A followed user publishes a new trip | All followers |
| `NEW_STOP` | A followed user adds a stop to an existing trip | All followers |
| `FOLLOW_REQUEST` | Someone requests to follow a private profile | Owner of the profile |
| `LIKE` | Someone likes one of the user's trips | Owner of the trip |

**Where a notification leads** (deep link via Navigation Compose `navDeepLink`; not to the Settings screen):
*   `NEW_TRIP` → **Trip Detail Screen** of that trip.
*   `NEW_STOP` → **Trip Detail Screen**, scrolled to the stop (alternative: Map with `MapSelection.EntrySelected(tripId, placeIndex)`).
*   `FOLLOW_REQUEST` → **Follow requests list** of the own profile. In the in-app activity list the request can be accepted/declined directly in the row.
*   `LIKE` → **Trip Detail Screen** of the own trip.
*   If the user is logged out, the app shows Login first and then continues to the target. If the content is no longer visible (trip deleted, unfollowed, profile switched to private), the target shows "Not available anymore".

**In-app activity list:** a bell icon with an unread badge in the top bar of the **own Profile**, next to the Settings gear, opens an "Activity" screen (new route, no extra bottom tab). It lists `users/{uid}/notifications` plus the derived new trips, newest first. *(Current: the Worker also writes the new trips and stops into `users/{uid}/notifications`, so the list only reads that subcollection, limited to the last 30 days.)* Opening the screen marks entries as read; tapping the actor's avatar opens their profile.

**Grouping:** to avoid spam, events are grouped per trip, e.g. "Anna and 4 others liked *Gran Canaria 2026*" or "Tom added 3 new stops to *Iceland*". *(Current: the Activity list groups likes and new stops per trip (`groupActivity` in `data/model/Activity.kt`). Lock screen pushes are not counted; a new like or stop on the same trip replaces the previous notification through its tag.)*

**Delivery to the lock screen.** Firebase Cloud Messaging itself is free, but sending a message needs a server that holds the secret service account key. The key must never be shipped in the APK, and Cloud Functions need the paid Blaze plan. Two free options without a credit card:

*   **Option A: Local notifications via WorkManager polling (no server)**
    *   A periodic `WorkManager` job (minimum interval 15 minutes, `NetworkType.CONNECTED`) runs while the user is logged in.
    *   It loads new `users/{uid}/notifications` documents and new trips/stops of followed users since `lastCheckedAt` (stored locally), filters them by `notificationPrefs`, and shows local notifications with `NotificationCompat`.
    *   *Pros:* completely free, no server, no secrets, works from API 24, least effort.
    *   *Cons:* not real time (15 minutes or more); Doze mode and some manufacturers (Xiaomi, Huawei, Samsung battery optimization) delay or stop background jobs; every check costs Firestore reads (uncritical within the Spark limit of 50,000 reads/day).
*   **Option B: Real push via FCM and a free serverless function**
    *   A small function on a free host without credit card (e.g. **Cloudflare Workers** free plan) holds the service account key as a secret.
    *   Flow: the app writes the event to Firestore as usual and then calls the function (e.g. `POST /notify`) with the user's **Firebase ID token**. The function verifies the token, reads the recipients' `fcmTokens` and `notificationPrefs` via the Firestore REST API, and sends the message via the **FCM HTTP v1 API**. For `NEW_TRIP`/`NEW_STOP` it sends to all followers.
    *   The app registers its FCM token (section 4.7) and shows incoming messages in a `FirebaseMessagingService`.
    *   *Pros:* real time and reliable, also when the app is closed.
    *   *Cons:* a second project to maintain (TypeScript/JavaScript, deployment, secrets); no automatic Firestore triggers, so if the call fails (e.g. offline) the push is lost (the in-app activity entry stays).
*   **Decision:** Option B, so notifications arrive in real time while the project stays free and on the Spark plan.
*   *Earlier recommendation:* Option A for the course project (least risk, no server). The data model (sections 4.6 and 4.7) is the same for both, so switching to Option B later does not require schema changes.

**Common requirements (both options):**
*   **Runtime permission:** `POST_NOTIFICATIONS` on Android 13+ (API 33), requested with a short explanation, e.g. after login or when the user enables notifications in Settings.
*   **Channels:** one `NotificationChannel` per type ("New trips", "Follow requests", "Likes") so users can turn them off in the system settings. Channels exist from API 26; on API 24–25 `NotificationCompat` ignores them.
*   **Lock screen privacy:** `VISIBILITY_PRIVATE` with a `publicVersion` ("New activity in Tripping"), so details are hidden on a locked phone if the user's system setting asks for it.
*   **Settings:** the switches in Settings (section 5.6) write `users.notificationPrefs`; both options respect them.
*   **Accessibility:** the bell icon has a `contentDescription` such as "Notifications, 3 unread"; accept/decline buttons have 48 dp touch targets.
*   **Architecture:** notification data sits behind an interface in `data/remote/` (mock first, Firestore later) and is passed to the ViewModel as a constructor parameter, so grouping and unread counting can be unit-tested with fakes.

---

## 6. Performance & Low-End Device Optimization Strategy
1.  **Client-Side Image Compression:** Before uploading any photo, downscale images to a maximum dimension of `1080px` and compress as WebP/JPEG at `80%` quality using Android's `Bitmap` APIs in `Dispatchers.IO`. *(Implemented in `PhotoCompressor` as JPEG 80 %, stored as blobs in Firestore instead of Firebase Storage.)*
2.  **Compose Stability & Lazy Lists:**
    *   Mark all domain models as `@Immutable` or `@Stable` to prevent unnecessary recompositions.
    *   Always supply a unique `key = { it.tripId }` in every `LazyColumn` (`Explore` and `Profile` screens).
3.  **Map Pin Optimization:**
    *   Cache custom colored pin bitmaps (keyed by color, selected state and shape) instead of recreating them on every recomposition. *(Implemented: each bitmap is added once as a MapLibre style image; all pins are features of one GeoJSON source drawn by a single symbol layer.)*
    *   Use marker clustering if a user has > 100 pins in a zoomed-out view. *(Implemented: nearby pins are grouped into numbered cluster bubbles at any pin count.)*
4.  **Pagination:** Load the `Explore` feed and `Profile` trip list in pages of 15–20 items using Firestore cursors (`startAfter`). *(Implemented with pages of 20; the map loads the newest 100 own trips.)*

---

## 7. Phased Implementation Roadmap

*   [x] **Phase 0: Project Setup & Theme**
    *   [x] Android Studio project initialized with Jetpack Compose.
    *   [x] Brand color palette integrated in `Color.kt` and `Theme.kt`.
*   [x] **Phase 1: Navigation & UI Skeleton**
    *   [x] Set up Jetpack Navigation graph (Auth Graph + Main BottomBar Graph).
    *   [x] Build `BottomNavigationBar` component with `Friends`, `Map` (default), and `Profile` tabs[cite: 2].
    *   [x] Create placeholder screens and verify WCAG AA contrast ratios.
*   [x] **Phase 2: Firebase Setup & Authentication**
    *   [x] Connect project to Firebase (Auth, Firestore)[cite: 3]. *(Live sync between devices, transactions for every update, load-error handling with retry. Cloud Storage is not used; photos are blobs in Firestore.)*
    *   [x] Build Onboarding screen (shown once). *(Six-page tour, flag in SharedPreferences, replay from Settings.)*
    *   [x] Build Login, Register (with unique username transaction), and Forgot Password screens[cite: 3]. *(Login with e-mail or username, persistent session, password reset e-mail.)*
*   [ ] **Phase 2b: Backend hardening** *(future to-do)*
    *   [ ] Write Firestore security rules and keep them versioned in the repo. *(Versioned in `firebase/firestore.rules` and tested with the emulator; `user_private` and `users/{uid}/notifications` are protected, but `users`, `trips` and `usernames` still use the time-limited test-mode rule.)*
*   [x] **Phase 3: Core Map & Data Creation (Trips & Entries)**
    *   [x] Integrate Map SDK on the Main Page[cite: 2] (MapLibre with OpenFreeMap tiles, replacing the first osmdroid version; pins of the user's trips, zoom buttons, zoom-dependent pin size).
    *   [x] Build the `+` FAB and Long-Press flows opening the Add Trip / Add Entry menu[cite: 2] (saved to Firestore).
    *   [x] Implement Location Search (Geocoding API) & Photo Picker with image compression. *(Photon text search incl. regions/countries, Nominatim reverse geocoding, multi-photo picker, compressed photos stored as blobs in Firestore.)*
    *   [x] Implement single-tap (Trip highlight + overview sheet) and double-tap (Entry detail sheet) pin logic. *(Once a trip is highlighted, tapping any of its pins opens that stop.)*
*   [x] **Phase 4: Profile & Settings** *(persisted in Firestore)*
    *   [x] Build Profile header (stats, avatar) and vertical Trip list[cite: 2]. *(Avatar and trip photos are compressed and stored as blobs in Firestore.)*
    *   [x] Build Followers / Following lists and follow/unfollow logic[cite: 2].
    *   [x] Build follow requests for private profiles (send, cancel, accept, decline).
    *   [x] Build Settings screen (Private profile switch & Logout). *(Also includes profile photo, username / e-mail editing, password change, notification switches and "Show app tour".)*
    *   [x] Trip detail screen and Edit Trip screen (edit places, add photos, delete trip).
*   [x] **Phase 5: Social Friends Feed**
    *   [x] Build User Search bar in Friends screen[cite: 2]. *(Server-side, case-sensitive prefix search on `username` and trip `name`.)*
    *   [x] Build Messenger-style Feed UI (left-aligned for friends, right-aligned for self)[cite: 2], including likes.
    *   [x] Connect Firestore queries (respecting private profiles and accepted follows) and pagination.
*   [x] **Phase 5b: Notifications** (section 5.7, Option B)
    *   [x] Decide between Option A (WorkManager polling) and Option B (FCM + serverless function). *(Option B with a Cloudflare Worker.)*
    *   [x] Activity model and data source, Activity screen with bell icon and unread badge (own Profile), deep links to the targets.
    *   [x] Firestore subcollection `users/{uid}/notifications` with security rules. *(Written only by the Worker; rules in `firebase/firestore.rules`.)*
    *   [x] Notification channels, `POST_NOTIFICATIONS` permission, lock screen notifications.
    *   [x] Notification switches in Settings (`user_private/{uid}.notification_prefs`).
*   [ ] **Phase 6: Accessibility Audit & Performance Profiling**
    *   [ ] Run Android Accessibility Scanner on all screens (verify 48dp touch targets & TalkBack labels).
    *   [ ] Profile memory and frame rates on an emulated low-end device (e.g., 2GB RAM profile).