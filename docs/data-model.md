# Data model (Cloud Firestore)

What the app actually stores, how it reads it and why. The code is the source of truth:
`data/remote/AppDataRepository.kt` (users, trips, photos), `AuthRepository.kt` (registration, login)
and `ActivityRepository.kt` / `DeviceTokens.kt` (notifications). [plan.md](plan.md) section 4 shows the original
target schema, which differs in several points.

All field names are snake_case. The project runs on the free **Spark** plan, so there is no Cloud
Storage: photos are stored as blobs inside Firestore documents.

## Collections

### `users/{uid}`: one document per Firebase Auth account

```
users/{uid}
- realname: string            set at registration
- username: string            login name, unique (see usernames)
- avatar_url: string?         external photo URL (old data and preview fixtures only)
- avatar_photo: blob?         the profile photo as JPEG bytes
- is_private: bool            the private-profile switch in Settings
- follower_ids: [uid]         accepted followers
- following_ids: [uid]        profiles this user follows
- pending_requests: [uid]     follow requests waiting for this user's answer
- created_at: timestamp       server time at registration
```

The password is never stored here; Firebase Auth owns the credentials. The e-mail is not stored here
either, because every signed-in user can read this document: the app shows the own address from
Firebase Auth, and the username claim holds it for the login by username. Follows and follow requests are
id arrays on the user document instead of separate collections, so one read gives the whole network
of a user.

### `usernames/{username}`: atomic username claim

```
usernames/{username}
- uid: string                 owner of the name
- email: string               e-mail of the account, for login and password reset by username
```

Registration claims the name and creates `users/{uid}` in the **same transaction**. If two people
register the same name at the same moment, Firestore serialises both transactions, the second one
re-runs, finds the claim and fails with `USERNAME_TAKEN`.

- Before the Auth account is even created, a read of `usernames/{username}` rejects names that are
  already taken.
- **Login and password reset by username** read the claim to find the e-mail (Firebase Auth only knows
  e-mails). It is the only document readable without a session, one name at a time; the collection
  cannot be listed.
- **Renaming** in Settings (`updateAccount`) runs one transaction: it claims the new name, deletes the
  old claim and updates `users/{uid}`. An existing claim therefore always belongs to a current name.
- **Changing the e-mail** updates Firebase Auth first, then the claim in the same transaction.
- If the profile document is missing after an interrupted registration, the app rebuilds it together
  with its claim (`healMissingProfile`), from the **Auth display name** (the username chosen at
  sign-up) only — the e-mail never becomes a username. A claim already held by the registering
  account is that repair: the registration transaction rewrites it instead of failing with
  `USERNAME_TAKEN`.

### `trips/{tripId}`: one document per trip, stops included

```
trips/{tripId}
- name: string
- author_id: uid
- pin_color: string           hex, e.g. "#DB6637"
- created_at: timestamp       feeds are ordered by it, newest first
- liked_by: [uid]             the like count is the array size
- places: [                   ordered; the index is the placeIndex the map uses
    {
      name: string
      date: string            "dd/MM/yyyy"; a trip can span several days
      description: string     the text of the stop
      latitude: double?       places without coordinates are not drawn
      longitude: double?
      kind: string            "LOCALITY" | "REGION" | "COUNTRY"
      bounds: map?            north / south / east / west, only for regions and countries
      photos: [ { id: string, url: string?, description: string } ]
    }
  ]
- photo_blobs: map?           photo id -> JPEG bytes of the trip's photos
```

**Why `places` is an array and not a subcollection:** a whole trip is a single read instead of one read
per stop, and the map selects stops by their index.

### `user_private/{uid}`: private data of a user

```
user_private/{uid}
- fcm_tokens: [string]        FCM tokens of the user's devices
- notification_prefs: map?    { new_trips, follow_requests, likes }: bool, a missing key counts as on
- updated_at: timestamp
```

This is kept out of `users/{uid}` because every logged-in user can read that document.

- The app adds its token (`arrayUnion`) at every session start and in `onNewToken`.
- At logout the app deletes the token in FCM (`deleteToken()`). The Worker then removes the stale entry
  the next time FCM answers `404 UNREGISTERED` for it. Removing it from Firestore at logout would race
  with the sign-out.
- The switches in Settings write `notification_prefs`.

### `users/{uid}/notifications/{id}`: activity list

```
users/{uid}/notifications/{id}
- type: "LIKE" | "FOLLOW_REQUEST" | "NEW_TRIP" | "NEW_STOP"
- actor_id: uid
- actor_name: string          username at the time, so the list needs no extra reads
- trip_id: string?            LIKE, NEW_TRIP, NEW_STOP
- trip_name: string?          LIKE, NEW_TRIP, NEW_STOP
- place_index: number?        NEW_STOP
- place_name: string?         NEW_STOP
- created_at: timestamp
- read: bool
```

**Only the notify Worker creates these documents** (see [notify-worker/README.md](../notify-worker/README.md)).
The app reads the last 30 days (at most 100 entries, live), sets `read` and can delete entries. The ids
are deterministic, which prevents duplicates:

| Type | Id |
|------|----|
| `LIKE` | `like_{tripId}_{actorId}` |
| `FOLLOW_REQUEST` | `followRequest_{actorId}` |
| `NEW_TRIP` | `trip_{tripId}` |
| `NEW_STOP` | `stop_{tripId}_{placeIndex}` |

The Activity screen groups likes and new stops of the same trip into one row (`groupActivity` in
`data/model/Activity.kt`).

## Photos

1. The user picks photos with the system photo picker.
2. On `Dispatchers.IO`, `JpegPhotoCompressor` decodes them at a reduced sample size, scales them down
   and compresses them to JPEG:
   - profile photo: longest side 1080 px, quality 80 %
   - trip photos: longest side 900 px, quality 75 %, because several of them share one document
3. The bytes are written as a blob: `avatar_photo` on the user, `photo_blobs[photoId]` on the trip.
4. On every read, each device writes its own `file://` copy (e.g. under `cacheDir/trip-photos/`) for
   Coil. That copy is never written back, so the blob stays the source of truth.

`photos[].url` only ever holds real `http(s)` URLs (old data and previews). A local `content://` URI from
the picker never reaches the database: it dies on restart and other devices cannot read it. The blob of
a photo removed from every stop is dropped in the same transaction that saves the edit.

## Deleting an account

Settings -> Account -> "Delete account" asks for the password (Firebase only deletes an account that
re-authenticated recently), then `AppDataRepository.deleteUserData` removes, in this order:

1. the user's trips (`trips where author_id == uid`), photos included;
2. the user's likes and relations in other documents: `liked_by` of other trips, `follower_ids`,
   `following_ids` and `pending_requests` of other users (each found with an `array-contains` query and
   removed with `arrayRemove` in batches of at most 500 writes);
3. `users/{uid}/notifications`, `user_private/{uid}` and the `usernames` claim (only if it still points
   to this uid);
4. `users/{uid}`, last, so a failed run can simply be repeated.

Only then the app invalidates its FCM token and deletes the Firebase Auth account, which ends the
session. Auth goes last because the rules of `user_private` and `notifications` need a signed-in owner.

- Activity entries **in other users' lists** that mention the deleted user (`actor_name`, trips) stay:
  only the Worker and their owners may delete them. Opening one shows "Trip not found".
- The trip queries download whole documents, photo blobs included (the Android SDK has no field masks);
  acceptable for a one-time action.
- The security rules allow this clean-up: removing the own uid from other people's arrays and deleting
  the own documents.

## Writes and live sync

- **Every change to an existing document runs in a transaction** (`updateUser`, `updateUserBatch`,
  `updateTrip`). The transaction reads the latest stored copy, applies the change and writes **only
  the fields whose value changed** (`changedFields`). A change made on another device in the meantime
  is therefore never overwritten by a stale local copy: a like from device A survives an edit from
  device B. Writing only changed fields is also what the security rules expect: a like or a follow on
  somebody else's document may touch nothing but one array.
- Following or unfollowing a public profile changes two user documents (own `following_ids`, the
  other's `follower_ids`), so it uses `updateUserBatch`, one transaction over both. A follow request
  on a private profile only adds the caller to the other user's `pending_requests`.
- Only creating a trip writes a whole new document (`saveTrip`). Its photos are stored just before,
  in a write that already carries `author_id`, so the document has an owner from the start.
- If a write fails, the ViewModel reverts its optimistic change and shows a global warning.
- **Scoped snapshot listeners:** one on the own user document and one per 30-id chunk of the feed
  network, merged with `combine`. A like or an accepted request made on another device appears without
  restarting the app. The feed listener restarts when the network changes (follow or unfollow).

## Queries

The app never downloads a whole collection. `AppUiState.users` / `trips` are a cache of loaded
documents, not a copy of the database: `load()` fetches the own profile and the first feed page, and
every screen fetches what it needs on demand.

| Purpose | Query | Size |
|---------|-------|------|
| Own profile | `users/{uid}` | 1 |
| Feed page | `trips where author_id in [me, …following] order by created_at desc limit 20 startAfter <cursor>`, in chunks of 30 ids | 20 |
| Live feed | same query, one snapshot listener per 30-id chunk | 20 |
| Profile trips | `trips where author_id == X order by created_at desc limit 20 startAfter <cursor>` | 20 |
| Trip count (stats) | `trips where author_id == X`, **count aggregation**, no download | – |
| People search | `users where username >= prefix and username < prefix + "" order by username limit 20` | 20 |
| Trip search | `trips where name >= prefix and name < prefix + "" order by name limit 20` | 20 |
| Several users | `users where documentId in [...]`, in chunks of 30 | – |
| Username taken (registration, Settings) | `usernames/{username}` | 1 |
| Username login, password reset | `usernames/{username}` (e-mail of the claim) | 1 |
| Own trips (map) | `trips where author_id == me order by created_at desc limit 100` | 100 |
| Activity | `users/{uid}/notifications where created_at > now - 30 days order by created_at desc limit 100` | 100 |

- **Pagination:** a "Load more trips" footer (`LoadMoreFooter`) with its own spinner, error and retry.
  The cursor is the last `DocumentSnapshot` of a page and only moves when a page really arrived, so a
  retry fetches the same page again. The footer disappears at the end of the list.
- **On demand:** routes fetch their own documents (`ensureProfile`, `ensureTrip`, `ensureMyTrips`). The
  search runs one query per keystroke and cancels the previous one. A locked profile (private, not
  followed) only loads its user document: no trips, no count, no lists.
- **Visibility:** the feed only queries the own network. Trip search results are checked against their
  author's privacy, and hidden trips never enter the cache. People search never returns the logged-in
  user.

### Required composite index

```
Collection: trips
Fields:     author_id  Ascending
            created_at Descending
```

The feed query (`author_id in` + `order by created_at desc`) needs it, and Firestore reuses it for the
profile query. It was created by hand in the Firebase console. Without it the feed fails and the screens
show their load-error state with a retry. The searches need no extra index, since each one is a range on
a single field.

## Limitations

- Searches are **case-sensitive prefix** queries: "nic" finds "nicolas", "NIC" finds nothing. Only the
  start of `username` / trip `name` is matched.
- The map loads only the user's **100 most recent trips**.
- An `in` filter takes at most 30 values, so larger networks need several queries (the feed merges them).
- Photos share the **1 MiB per document** limit; a trip with very many photos could reach it.
- Photos added before blobs were introduced still hold dead `content://` URIs and have to be added again.
- EXIF orientation is not applied, so some camera photos may appear sideways.
