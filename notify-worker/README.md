# notify-worker

Cloudflare Worker that sends Tripping's push notifications through Firebase Cloud Messaging (FCM).
TypeScript, deployed with Wrangler. Gradle ignores this folder.

## Why it exists

Sending an FCM message needs an OAuth token made from the Firebase project's **service account key**.
That key gives admin access to the whole project, so it must never ship inside the APK. Cloud Functions
would be the usual place for it, but they need the paid Blaze plan. This Worker runs on Cloudflare's
free plan, holds the key as a secret and is the only component that sends pushes.

## Flow

```
App of user A (e.g. A likes a trip of B)
  1. saves the change to Firestore (transaction)
  2. on success: POST /notify   Authorization: Bearer <Firebase ID token of A>
                                { "type": "LIKE", "tripId": "abc" }
        │
        ▼
Worker
  3. verifies the ID token                → the caller really is A
  4. reads Firestore                      → the event really happened; finds the recipients
  5. claims a dedupe key in KV            → repeats within the window stop here
  6. writes users/{uid}/notifications/{id} for every recipient
  7. reads the recipients' FCM tokens and preferences, sends one data message per device
        │
        ▼
Phone of B: notification within about a second
```

**Core rule:** the app only reports *what happened*. The Worker never trusts recipients or texts from
the app and derives them from Firestore. Otherwise any logged-in user could push anything to anybody.

## API

`POST /notify` with the header `Authorization: Bearer <Firebase ID token>` and a JSON body:

| `type` | Body | Checked in Firestore | Recipients | Preference |
|--------|------|----------------------|------------|------------|
| `LIKE` | `{ tripId }` | the trip exists and the caller is in `liked_by` | trip author | `likes` |
| `FOLLOW_REQUEST` | `{ targetUserId }` | the caller is in the target's `pending_requests` | target user | `follow_requests` |
| `NEW_TRIP` | `{ tripId }` | the caller is the trip's `author_id` | the caller's `follower_ids` | `new_trips` |
| `NEW_STOP` | `{ tripId, placeIndex }` | the caller is the author and `places[placeIndex]` exists | the caller's `follower_ids` | `new_trips` |

- The caller is never notified about their own action.
- If a recipient turned the type off, the activity entry is still written, but no push is sent.
- Ids must match `[A-Za-z0-9_-]{1,128}`, so they cannot escape their collection.

| Response | Meaning |
|----------|---------|
| `202` | handled, also when nothing had to be sent |
| `400` | malformed body |
| `401` | missing or invalid ID token |
| `403` | the event cannot be found in Firestore |
| `404` / `405` | wrong path / method |

The app calls the Worker fire-and-forget after a successful write (`WorkerPushNotifier` in
`data/remote/PushNotifier.kt`) and ignores the response. Only stops added with "Add location to this
trip" send `NEW_STOP`; stops added on the Edit Trip screen do not.

## Message format

**Data-only** FCM messages with `android.priority = "high"`, so they wake the device in Doze. All values
are strings:

```json
{
  "type": "NEW_STOP",
  "actor_id": "uid123",
  "actor_name": "anna",
  "trip_id": "abc",
  "trip_name": "Gran Canaria 2026",
  "place_index": "2",
  "place_name": "Roque Nublo"
}
```

The app builds the visible notification itself (`notifications/PushNotifications.kt`): channel, English
text, deep link and lock screen visibility. `NEW_TRIP` and `NEW_STOP` of the same trip share a
notification tag, as do likes on the same trip, so a new one replaces the previous one instead of
stacking up.

## Duplicate protection

Each event claims a key in the KV namespace `DEDUPE` before anything is written. While the key exists,
repeats are ignored:

| Event | KV key | Lifetime |
|-------|--------|----------|
| `LIKE` (like / unlike / like) | `like:{tripId}:{actorId}` | 1 hour |
| `FOLLOW_REQUEST` (request / cancel / request) | `follow:{targetUserId}:{actorId}` | 1 hour |
| `NEW_TRIP` | `trip:{tripId}` | 1 hour |
| `NEW_STOP` (several stops in a row) | `stop:{tripId}` | 10 minutes |

When FCM answers `404 UNREGISTERED` for a token, the Worker removes it from `fcm_tokens`. A `400` is not
treated as an invalid token, because it can also mean a bad payload.

## Free-plan limits

| Service | Free allowance | Use per event |
|---------|----------------|---------------|
| FCM | unlimited | 1 request per device |
| Cloudflare Workers | 100,000 requests/day, 10 ms CPU, **50 subrequests per request** | 1 request |
| Cloudflare KV | 100,000 reads / 1,000 writes per day | 1 read + 1 write |
| Firestore (Spark) | 50,000 reads / 20,000 writes per day | 2–4 reads + 1 write per recipient |

- **Subrequests:** every Firestore call and every FCM send counts. The Worker therefore reads all
  recipients with one `batchGet`, writes all activity entries with one `commit` and removes invalid
  tokens with one more call. About 6 calls are fixed, so one event pushes to at most **40 devices**
  (`MAX_SENDS` in `src/notify.ts`). Further devices are skipped and logged.
- **CPU time:** trips and users hold photo blobs of up to 1 MiB. The Worker reads documents with a
  **field mask** (only the fields it needs), because downloading and parsing the blobs would exceed the
  10 ms limit.

## Code

```
src/index.ts       routing, token check, wiring of the real dependencies
src/notify.ts      event parsing and checks, dedupe, activity entries, fan-out
src/auth.ts        ID token verification (jose, Google JWKS)
src/google.ts      OAuth token from the service account (RS256), cached per isolate for 1 hour
src/firestore.ts   Firestore REST client (batchGet with field masks, commit, array remove)
src/fcm.ts         FCM HTTP v1 send
test/              vitest; runs notify.ts against in-memory fakes
wrangler.toml      project id and KV binding, no secrets
.dev.vars          local secrets (git-ignored)
```

- **ID token:** verified against the JWKS
  `https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com`, issuer
  `https://securetoken.google.com/tripping-a4ced`, audience `tripping-a4ced`.
- **OAuth token:** a JWT signed with the service account key, scopes `auth/datastore` and
  `auth/firebase.messaging`, exchanged at `https://oauth2.googleapis.com/token`.

## Commands

Run inside `notify-worker/` after `npm install`:

| Command | Purpose |
|---------|---------|
| `npm test` | vitest tests of the event handling, including forged events that must send nothing |
| `npm run typecheck` | TypeScript check |
| `npm run dev` | local Worker (`wrangler dev`, secrets from `.dev.vars`) |
| `npm run deploy` | deploy to `https://tripping-notify.n1klasb.workers.dev/notify` |

On Windows, run `npm test` from a path with an upper-case drive letter (`C:\...`). With `c:\...`, Vitest
loads its runner twice and fails with "failed to find the runner".

## Secret

`SERVICE_ACCOUNT` holds the service account JSON of the Firebase project. It is **never committed**:

1. Firebase console → Project settings → Service accounts → Generate new private key.
2. `npx wrangler secret put SERVICE_ACCOUNT` and paste the JSON. For `npm run dev`, put it in
   `.dev.vars` instead.
3. Keep the key file outside the repository; only the person who deploys needs it.

## Known limitations

- **Offline gap:** Firestore sends writes made offline later, but the Worker call is not repeated, so no
  push and no activity entry is created for that event.
- At most **40 devices** per `NEW_TRIP` / `NEW_STOP`.
- Stops added on the Edit Trip screen do not notify.
- Battery optimisations of some manufacturers (Xiaomi, Huawei, some Samsung settings) can still delay
  high-priority data messages.
