# Push notifications plan — FCM + Cloudflare Worker

Real-time push notifications for Tripping that stay **free** and keep the Firebase project on the
**Spark plan** (no credit card, no Cloud Functions). This is option B of PLAN.md section 5.7; the
triggers, deep link targets and UI requirements described there still apply.

## 1. Why a separate function is needed

Firebase Cloud Messaging (FCM) delivers messages for free and instantly, also when the app is
closed. **Sending** a message, however, needs an OAuth token created from the project's
**service account key**. That key grants admin access to the whole project, so it must never be
shipped in the APK. Cloud Functions would be the natural place for it, but they need the Blaze
plan. A **Cloudflare Worker** (free plan, no credit card) takes that role: it holds the key as a
secret and is the only component that sends push messages.

## 2. Architecture

```
App of user A (e.g. A likes a trip of B)
  1. writes the change to Firestore as today (transaction in AppDataRepository)
  2. on success: POST https://tripping-notify.<account>.workers.dev/notify
       Authorization: Bearer <Firebase ID token of A>
       { "type": "LIKE", "tripId": "abc" }
          │
          ▼
Cloudflare Worker  (secret: service account JSON)
  3. verifies the ID token                → the caller really is A
  4. reads Firestore via the REST API     → checks that the event really happened,
                                             finds the recipient(s)
  5. reads the recipients' FCM tokens and notification preferences
  6. writes the in-app activity entry     → users/{uid}/notifications/{id}
  7. sends a data message per device via the FCM HTTP v1 API
          │
          ▼
Phone of user B: notification within about a second
```

**Core rule:** the app only reports *what happened*. The Worker never trusts recipients or texts
sent by the app; it derives them from Firestore. Otherwise any logged-in user could send arbitrary
pushes to anybody.

## 3. Costs and limits

| Service | Free allowance | Usage by Tripping |
|---|---|---|
| FCM | unlimited | 1 request per device and event |
| Cloudflare Workers (free) | 100,000 requests/day, 10 ms CPU per request, **50 subrequests per request** | 1 request per event |
| Cloudflare KV (free) | 100,000 reads / 1,000 writes per day | dedupe keys (section 7) |
| Firestore (Spark) | 50,000 reads / 20,000 writes per day | 2–4 reads + 1 write per recipient-event |

**The 50-subrequest limit** caps the fan-out of `NEW_TRIP` / `NEW_STOP`: every Firestore REST call
and every FCM send is one subrequest. The Worker therefore batches: it reads the recipients'
private documents with one `batchGet`, writes all activity entries with one `commit` and removes
invalid tokens with one more. That leaves about 6 fixed calls, so one event sends at most
**40 pushes** (`MAX_SENDS`). That is enough for the course project; further devices are skipped
and logged (a later step could split the fan-out over several Worker calls).

**The 10 ms CPU limit** is why the Worker reads documents with a **field mask** (only the fields
it needs): trips and users carry their photos as blobs of up to 1 MiB (`photo_blobs`,
`avatar_photo`, see db_plan.txt), and downloading and parsing them would exceed it.

## 4. Data model additions

Field names follow the snake_case style of `db_plan.txt`.

### `user_private/{uid}` — one private document per user (new)

```
user_private/{uid}
- fcm_tokens: [string]          (FCM registration tokens of the user's devices)
- notification_prefs: {         (switches in Settings; default all true)
    new_trips: bool,
    follow_requests: bool,
    likes: bool
  }
- updated_at: timestamp
```

*Why not the `users` document:* `users/{uid}` is readable by every logged-in user, and tokens and
preferences are private. *Why not a `fcmTokens` subcollection (PLAN.md 4.7):* the Worker can read
the private documents of many recipients with **one** `documents:batchGet` call, which keeps the
fan-out within the subrequest limit.

### `users/{uid}/notifications/{id}` — in-app activity list (PLAN.md 4.6)

```
users/{uid}/notifications/{id}
- type: "NEW_TRIP" | "NEW_STOP" | "FOLLOW_REQUEST" | "LIKE"
- actor_id: uid
- actor_name: string            (username when the entry was created)
- trip_id: string?
- trip_name: string?
- place_index: number?          (NEW_STOP only)
- place_name: string?           (NEW_STOP only)
- created_at: timestamp
- read: bool
```

The names are copied into the entry by the Worker, so the activity list needs no further reads
(trips and users carry photo blobs). Entries written before the names were stored show
"Someone" / "a trip".

Deterministic ids prevent duplicates: `like_{tripId}_{actorId}`, `followRequest_{actorId}`,
`trip_{tripId}`, `stop_{tripId}_{placeIndex}`. **Only the Worker creates these documents**, so the
client never writes into another user's data for notifications.

## 5. Worker API

`POST /notify`, header `Authorization: Bearer <Firebase ID token>`, JSON body:

| `type` | Body | Worker checks in Firestore | Recipients |
|---|---|---|---|
| `LIKE` | `{ tripId }` | trip exists, caller is in `liked_by`, caller is not the author | trip author |
| `FOLLOW_REQUEST` | `{ targetUserId }` | caller is in `pending_requests` of the target | target user |
| `NEW_TRIP` | `{ tripId }` | caller is `author_id` of the trip | all `follower_ids` of the caller |
| `NEW_STOP` | `{ tripId, placeIndex }` | caller is the author, `places[placeIndex]` exists | all `follower_ids` of the caller |

Common rules for every type:
- Never notify the caller about their own action.
- Skip the push for recipients whose `notification_prefs` switch for that type is off; the in-app
  activity entry is still written.
- Responses: `202` accepted (also when nothing had to be sent), `400` bad body, `401` invalid
  token, `403` event not found in Firestore. The app ignores the response apart from logging in
  debug builds.

## 6. FCM message format

**Data-only messages** with `android.priority = "high"` (needed to wake the device in Doze):

```json
{
  "message": {
    "token": "<device token>",
    "android": { "priority": "high" },
    "data": {
      "type": "LIKE",
      "actor_id": "uid123",
      "actor_name": "anna",
      "trip_id": "abc",
      "trip_name": "Gran Canaria 2026",
      "place_index": ""
    }
  }
}
```

The app builds the visible notification itself, which gives it control over channels, texts
(English), grouping and deep links. All `data` values must be strings.

## 7. Spam and duplicate protection

Every event claims a KV key before anything is written or sent; while the key exists, repeated
calls send nothing:

| Event | KV key | TTL |
|---|---|---|
| `LIKE` (like / unlike / like) | `like:{tripId}:{actorId}` | 1 hour |
| `FOLLOW_REQUEST` (request / cancel / request) | `follow:{targetUserId}:{actorId}` | 1 hour |
| `NEW_TRIP` | `trip:{tripId}` | 1 hour |
| `NEW_STOP` (several stops in a row) | `stop:{tripId}` | 10 minutes |

On the device, `NEW_TRIP` and `NEW_STOP` share the notification tag `trip_{tripId}`, so a new stop
replaces the previous notification of that trip instead of stacking up.

- **Invalid tokens:** when FCM answers `404 UNREGISTERED` for a token, the Worker removes it from
  `fcm_tokens`. (`400 INVALID_ARGUMENT` is not used for this: it can also mean a bad payload,
  which must not delete valid tokens.)

## 8. App changes (Android)

New library (needs team approval, see AGENTS.md): `com.google.firebase:firebase-messaging` via the
existing Firebase BoM. Nothing else is needed; the HTTP call uses `HttpURLConnection` like the
geocoder.

1. **Token registration** (`DeviceTokens` in `data/remote/`): whenever a session starts and in
   `FirebaseMessagingService.onNewToken`, add the token to `user_private/{uid}.fcm_tokens`
   (`arrayUnion`). On logout the app calls `FirebaseMessaging.deleteToken()`, so the device gets no
   more pushes; the stale entry is removed by the Worker the next time FCM answers `404` for it.
   (Removing it from Firestore at logout would race with the sign-out: the write would wait in the
   offline queue until the same user logs in again.)
2. **`PushNotifier` interface** in `data/remote/` following the existing pattern:
   ```kotlin
   fun interface PushNotifier {
       suspend fun notify(event: PushEvent)
   }
   ```
   with `WorkerPushNotifier` (gets the ID token via `FirebaseAuth.currentUser.getIdToken(false)`
   and posts to the Worker) and a fake for tests. `AppViewModel` receives it as a constructor
   parameter with a default and calls it **after** a successful Firestore write, fire-and-forget in
   `viewModelScope`. A failed call is not shown to the user (the data change itself succeeded).
3. **`TrippingMessagingService`** (`FirebaseMessagingService`): reads the `data` map, checks the
   type, and shows a `NotificationCompat` notification.
4. **Channels** (created at app start, API 26+): "New trips", "Follow requests", "Likes".
5. **Permission:** `POST_NOTIFICATIONS` on API 33+, requested with a short explanation after login
   (or when a switch in Settings is turned on).
6. **Deep links:** the notification's `PendingIntent` opens `MainActivity` with extras
   (`type`, `trip_id`, `place_index`); `PamnApp` navigates to the trip detail or the follow
   requests list (targets in PLAN.md 5.7). Logged out → Login first, then the target. The follow
   requests list is a dialog of the Profile tab, so that tab opens with the dialog showing.
7. **Lock screen:** `VISIBILITY_PRIVATE` with a `publicVersion` ("New activity in Tripping").
8. **Settings:** three switches writing `user_private/{uid}.notification_prefs`.
9. **Activity screen:** bell icon with unread badge on the **own profile**, next to the Settings
   gear, opens the list of `users/{uid}/notifications` (newest first, last 30 days, at most 100).
   Likes and stops of the same trip share a row ("anna and 2 others liked …"). Pending follow
   requests can be accepted or declined in the row. A row is marked as read when it is used
   (opened, avatar, accept / decline); the check mark in the top bar marks all as read. Leaving
   the list changes nothing.

## 9. Worker project

Lives in this repository in its own folder, `notify-worker/` (TypeScript, Wrangler); Gradle
ignores it.

```
notify-worker/
├── src/index.ts        # routing, auth check, wiring of the real dependencies
├── src/notify.ts       # event parsing and checks (section 5), dedupe, activity entry, fan-out
├── src/auth.ts         # ID token verification (jose, Google JWKS)
├── src/google.ts       # OAuth token from the service account (RS256 via jose), cached
├── src/firestore.ts    # REST client (batchGet, patch, array remove)
├── src/fcm.ts          # FCM HTTP v1 send
├── test/               # vitest, runs notify.ts against in-memory fakes
├── wrangler.toml       # project id, KV binding, no secrets
└── .dev.vars           # local secrets, git-ignored
```

Deployed at `https://tripping-notify.n1klasb.workers.dev/notify`. Commands (run inside
`notify-worker/`): `npm test`, `npm run typecheck`, `npm run deploy`. On Windows, run `npm test`
from a path with an upper-case drive letter (`C:\...`); with `c:\...` Vitest loads its runner twice
and fails with "failed to find the runner".

- **ID token check:** `jose.jwtVerify` with the JWKS
  `https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com`,
  issuer `https://securetoken.google.com/tripping-a4ced`, audience `tripping-a4ced`.
- **OAuth token:** JWT signed with the service account's private key, scopes
  `https://www.googleapis.com/auth/datastore` and
  `https://www.googleapis.com/auth/firebase.messaging`, exchanged at
  `https://oauth2.googleapis.com/token`; valid for 1 hour and cached in memory per Worker isolate,
  so it is not re-signed on every request (saves CPU time, a subrequest and KV writes).
- **Endpoints used:** `https://firestore.googleapis.com/v1/projects/tripping-a4ced/databases/(default)/documents/...`
  and `https://fcm.googleapis.com/v1/projects/tripping-a4ced/messages:send`.
- **Secrets:** the service account JSON is stored with `wrangler secret put SERVICE_ACCOUNT` and
  **never committed**. It is created once in the Firebase console (Project settings → Service
  accounts → Generate new private key) and kept only by the person who deploys the Worker.

## 10. Security rules (part of Phase 2b in PLAN.md)

The Worker uses the service account and bypasses the rules; the rules protect the new data from
clients:

- `user_private/{uid}`: read and write only if `request.auth.uid == uid`.
- `users/{uid}/notifications/{id}`: read and delete only by `uid`; update only the `read` field;
  **no client creates** (only the Worker writes them).

The rules live in `firebase/firestore.rules` and are published by copying them into the Firebase
console (Firestore → Rules). `npm test` in `firebase/` checks them against the local Firestore
emulator (project `demo-tripping`, never the real one; needs Java). Because rules are OR-combined,
the still-open collections (`users`, `trips`, `usernames`) are listed one by one instead of with a
recursive catch-all, which would open the protected paths again.

## 11. Known limitations

- **Offline gap:** Firestore queues writes made offline and sends them later, but the Worker call
  is not repeated. If the device is offline at that moment, no push and no activity entry is
  created. Acceptable for the course project; a later fix is a WorkManager retry (another
  library).
- **Fan-out cap** of 40 devices per `NEW_TRIP` / `NEW_STOP` (section 3).
- Only stops added with "Add location to this trip" (`addPlaceToTrip`) notify; stops added on the
  Edit Trip screen do not.
- **Second project to maintain** (TypeScript, deployment, one secret).
- Manufacturer battery optimizations (Xiaomi, Huawei, some Samsung settings) can still delay
  high-priority data messages on individual devices.

## 12. Roadmap

*   [x] **Step 1: Preparation**
    *   [x] Team approval for `firebase-messaging`.
    *   [x] Cloudflare account (`n1klasb.workers.dev`) and service account key (kept outside the
        repo by the account owner).
    *   [x] Second test account `test2` (see AGENTS.md).
*   [x] **Step 2: Worker with `LIKE` and `FOLLOW_REQUEST`** (one recipient each)
    *   [x] ID token verification, OAuth token cache, Firestore REST helpers, FCM send.
    *   [x] Event checks of section 5, KV dedupe, token cleanup, activity document.
    *   [x] vitest tests for the checks; deployed with `wrangler deploy`.
*   [x] **Step 3: App basics**
    *   [x] `user_private` document, token registration / invalidation (`DeviceTokens`).
    *   [x] `PushNotifier` + fake, calls from `AppViewModel` after saved likes and follow requests,
        unit tests.
    *   [x] Messaging service, channels, permission, deep links, lock screen visibility
        (`notifications/` package).
*   [x] **Step 4: `NEW_TRIP` and `NEW_STOP`** (fan-out to followers, `stop:` dedupe, tag grouping;
    field masks so the Worker never reads photo blobs)
*   [x] **Step 5: Settings switches and Activity screen** (bell on the own profile, badge, list,
    mark as read)
*   [x] **Step 6: Security rules** for `user_private` and `notifications` (`firebase/`, tested with
    the emulator; published by copying them into the console).

## 13. Testing

- **App unit tests:** `AppViewModel` calls the fake `PushNotifier` with the right event only after
  a successful write and never for failed writes.
- **Worker tests:** vitest with mocked `fetch` for every type of section 5, including forged
  events (caller not in `liked_by`, not the author, own action) that must send nothing.
- **End to end:** two emulators (or emulator + phone) logged in with two accounts; check delivery
  with the app in the foreground, in the background and closed, the deep link of every type, and
  that switching a preference off stops that type.
