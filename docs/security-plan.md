# Plan: Firestore security rules for `users`, `trips` and `usernames`

Branch: `feature/security-rules` (from `develop`). Status: **done.** The rules are tested, the existing
data was cleaned up by hand, the rules are published and every flow passed the manual test
(24 November 2026; results in [pruebas.md](pruebas.md), section 3.2).

## 1. Goal and deadline

`users`, `trips` and `usernames` are still protected only by the test-mode rule `openAccess()` in
[firebase/firestore.rules](../firebase/firestore.rules), which expires on **30 December 2026**.

- **Until then**, any client with the public Firebase configuration can read, change and delete
  every profile, trip and username, even without an account.
- **After that date**, Firestore refuses every request to these collections and the app stops
  working (login by username, feed, map, profiles).

The goal is rules that allow exactly what the app does and nothing more, tested against the local
emulator, and published before the deadline (target: mid-December, so there is time to fix
problems).

`user_private` and `users/{uid}/notifications` already have tested rules and stay as they are. The
notify Worker uses a service account, which bypasses the rules, so it is not affected.

## 2. What the app does today (findings)

Every read and write in `AuthRepository.kt`, `AppDataRepository.kt` and `AppViewModel.kt` was checked.
Five things block simple rules and need **app changes first**:

| # | Finding | Why it is a problem |
|---|---------|---------------------|
| F1 | **Login and password reset by username query `users` before signing in** (`FirebaseAuthRepository.findUser`). Registration does the same for its username pre-check. | Rules would have to allow unauthenticated queries on `users`, which exposes every profile and every e-mail address to anyone. |
| F2 | **Every write sends the whole document** (`userToMap` / `tripToMap` with `SetOptions.merge()`), also when one user changes another user's document (follow, like). | Rules check which fields changed. A whole-document write can change fields by accident, e.g. `avatar_url: null` is added to a profile that never had the field, so a like or follow would be refused. |
| F3 | **Trip photos are stored before the trip exists** (`setTripPhoto` creates a document that only holds `photo_blobs`). | The rule cannot tell who owns such a document, because it has no `author_id` yet. |
| F4 | **Renaming does not update `usernames`** (Settings only queries `users` for a duplicate). Old claims stay behind ("stale claims") and some old accounts have no claim at all. | The claim collection cannot be trusted, so neither the rules nor the login lookup (F1) can rely on it. |
| F5 | **`healMissingProfile` recreates a profile without claiming its username.** | Same as F4: a profile without a matching claim. |

There is also a privacy point that is not a blocker but worth fixing in the same go:

| # | Finding | Why it matters |
|---|---------|----------------|
| F6 | `users/{uid}` holds the **e-mail address**, and every signed-in user can read every profile (people search). | Any account can collect all e-mail addresses. Relevant for GDPR (see [wiki-review.md](wiki-review.md)). |

## 3. Design of the rules

Helpers: `signedIn()`, `isOwner(uid)`, `changed()` = `request.resource.data.diff(resource.data).affectedKeys()`,
and two array helpers that check that an array changed by **exactly one given uid**, added or removed:

```
function addsOnly(field, value)    // new array = old array + [value], value was not in it
function removesOnly(field, value) // new array = old array - [value], value was in it
```

### 3.1 `users/{uid}`

| Operation | Who | Condition |
|-----------|-----|-----------|
| get, list | signed-in users | Needed for profiles, people search, follower lists and the feed. (Read privacy: see decision D1.) |
| create | the owner | Fields have the expected types; `follower_ids`, `following_ids`, `pending_requests` are empty; `is_private` is a bool; the username claim `usernames/{username}` points to this uid after the write (`getAfter`). |
| update | the owner | Must not add followers out of nowhere: `follower_ids` may only gain uids that were in `pending_requests` and leave it in the same write (accepting a request). `following_ids` may only gain a uid X if X's `follower_ids` contains the owner after the write (`getAfter`, same transaction). `pending_requests` may only shrink. A changed `username` must have a matching claim after the write. Everything else (name, photo, privacy, e-mail) is free. |
| update | another user C | Only **one** of these, and only that field (`changed().hasOnly([...])`): |
| | | follow a public profile: `follower_ids` adds C, the profile is not private, and C's `following_ids` contains the uid after the write; |
| | | unfollow: `follower_ids` removes C; |
| | | send a follow request: `pending_requests` adds C, the profile is private, C is not already a follower; |
| | | cancel a request: `pending_requests` removes C; |
| | | request accepted by C: `following_ids` adds C, the uid was in C's `pending_requests` before and is in C's `follower_ids` after the write; |
| | | cleanup (account deletion of C): `following_ids` removes C. |
| delete | the owner | – |

The account deletion flow (`deleteUserData`) only removes the user's own uid from other documents, which
these rules allow.

### 3.2 `trips/{tripId}`

| Operation | Who | Condition |
|-----------|-----|-----------|
| get, list | signed-in users | (Read privacy: see decision D1.) |
| create | the author | `author_id == auth.uid`; `liked_by` empty or missing. Also covers the photo-first write once it carries `author_id` (fix for F3). |
| update | the author | `author_id` does not change; `liked_by` may only change by the author's own uid (no fake likes). |
| update | another user | Only `liked_by` changes, and only by the caller's own uid (like / unlike / account cleanup). |
| delete | the author | – |

### 3.3 `usernames/{username}`

| Operation | Who | Condition |
|-----------|-----|-----------|
| get | anyone, also signed out | Needed for login and password reset by username (fix for F1). |
| list | nobody | Nobody can download the list of names. |
| create | signed-in user | `uid == auth.uid`, and `users/{uid}` has this username after the write (`getAfter`). |
| update | the claim owner | Only to keep the stored e-mail in sync (see D2); `uid` must not change. |
| delete | the claim owner | On rename (old name) and account deletion. |

### 3.4 Unchanged

`user_private/{uid}` and `users/{uid}/notifications/{id}` keep their current rules. The `openAccess()`
function and the date are removed.

## 4. App changes (before the rules)

All behind the existing interfaces, so the ViewModel tests keep using the fakes.

1. **Write only changed fields (F2).** `updateUser`, `updateUserBatch` and `updateTrip` compare the map of
   the stored copy with the map of the transformed copy and write only the keys whose value changed. If
   nothing changed, nothing is written. The comparison is a small pure function with its own unit test.
   This keeps the existing transactions and makes every cross-user write touch exactly one field.
2. **Username login through the claim (F1).** `findUser(username)` becomes a `get` of
   `usernames/{username}`, which returns the e-mail to sign in with (see D2). The registration pre-check
   reads the same document. No query on `users` runs before sign-in any more.
3. **Rename claims the new name (F4).** The new repository function `updateAccount` runs one transaction:
   check that `usernames/{new}` is free, create it (with the e-mail), delete `usernames/{old}`, update
   `users/{uid}`. Settings keeps `usernameTaken` (now a read of the claim) as a quick check before touching
   Firebase Auth. A name that is taken fails the transaction, so two users
   can no longer rename to the same name at the same moment.
4. **E-mail change updates the claim** in the same transaction as the profile.
5. **`healMissingProfile` claims the username (F5)** in a transaction, like the registration.
6. **Trip photos carry `author_id` (F3).** `setTripPhoto` writes the signed-in user's uid (only the author
   adds photos) together with the blob, so the first write already has an owner.
7. **Registration** keeps its transaction; the claim document gets the e-mail as well (D2).
8. **The e-mail leaves `users/{uid}`** (D3). The own e-mail comes from Firebase Auth, other profiles
   show none, and the duplicate check in Settings is dropped because Firebase Auth already refuses a
   taken address (`EMAIL_TAKEN`).
9. **Photo-blob clean-up fixed** (found while doing this): `updateTrip` removed unused blobs with a
   merge, which keeps nested map keys, so they were never removed. It now replaces the map.

## 5. Existing data: manual clean-up checklist

Done by hand in the Firebase console (decision D4). No migration code is added to the repository.
Do it **after** the new app build is installed on every test device and **before** publishing the rules,
while the old rules still allow every write.

1. **Note down the current state.** The Spark plan has no export, so copy the list of Auth accounts
   (Authentication → Users: uid and e-mail) and keep the currently published rules text for a rollback.
2. **Find accounts without a username claim.** For every document in `users`, check that
   `usernames/{username}` exists and its `uid` is that user's uid.
   - `test`, `test2` and `Pedro` are kept: if one of them has no claim, create it by hand
     (`uid`, `email` as in Firebase Auth).
   - Every other account without a claim is deleted (step 3).
3. **Delete an account without a claim.** Easiest: sign in as that account in the new app build and use
   Settings → Delete account, which removes everything below. If the password is unknown, by hand:
   - its trips (`trips` where `author_id` == uid);
   - its uid in other documents: `follower_ids`, `following_ids` and `pending_requests` of other users,
     `liked_by` of other trips;
   - `users/{uid}/notifications/*`, `user_private/{uid}`, `users/{uid}`;
   - the account in Authentication → Users.
4. **Add the e-mail to every remaining claim:** field `email` (string) with the account's e-mail from
   Firebase Auth.
5. **Delete stale claims:** a claim whose user's `username` is no longer the claim's name (left behind
   by a rename), or whose `uid` has no `users` document.
6. **Remove the `email` field from every `users` document.** The new rules refuse owner updates to a
   profile that still contains it.
7. **Delete trip documents without `author_id`** (photo blobs of a trip whose creation was cancelled).

## 6. Tests

1. **Rules tests** in [firebase/test/firestore.rules.test.ts](../firebase/test/firestore.rules.test.ts),
   run with `npm test` against the emulator. For every row of section 3 at least one allowed and one refused
   case, for example:
   - registration with claim succeeds; a profile with someone else's claim, with followers already filled
     in, or without a claim fails;
   - follow public profile (both documents in one batch) succeeds; adding yourself as a follower of a
     private profile, or adding someone else, fails;
   - follow request, cancel, accept (both documents), decline succeed; accepting a request that does not
     exist fails;
   - like and unlike succeed; changing someone else's trip name, `author_id` or another user's like fails;
   - username login lookup (`get` while signed out) succeeds, `list` on `usernames` fails, signed-out
     reads of `users` and `trips` fail;
   - account deletion cleanup (removing your own uid everywhere, deleting your own documents) succeeds.
2. **Kotlin unit tests** for the changed-fields helper and for the ViewModel flows whose repository calls
   change (rename, photos), with the fakes updated. `testDebugUnitTest` and `assembleDebug` must pass.
3. **Manual test in the emulator** after the rules are published, with `test`, `test2` and `Pedro`:
   register, login by e-mail and username, password reset by username, rename, e-mail change, follow and
   unfollow public, request / cancel / accept / decline private, like / unlike, create a trip with photos,
   edit, delete, delete account (only with a throwaway account if you agree), push notifications still
   arrive. Results go into [pruebas.md](pruebas.md).

## 7. Rollout order

Order matters, because old app builds will stop working with the new rules:

1. Merge the app changes (section 4) and install the new build on every test device.
2. Do the manual clean-up (section 5).
3. Publish the rules: **you** copy `firestore.rules` into the Firebase console (Firestore → Rules). I do not
   touch the console. Keep the current rules text to roll back if something breaks.
4. Run the manual test (section 6.3). If a flow fails, roll back in the console, fix, repeat.

## 8. Documentation to update

[firebase/README.md](../firebase/README.md) (what is protected, open task removed),
[docs/data-model.md](data-model.md) (claim with e-mail, rename, login lookup, e-mail location),
[README.md](../README.md) (known limitations), [plan.md](plan.md) (sections 4 and 8),
[AGENTS.md](../AGENTS.md) ("security rules are still open"), [wiki-review.md](wiki-review.md),
and in Spanish [pruebas.md](pruebas.md) / [memoria.md](memoria.md) (test counts, security section).

## 9. Decisions taken

| | Question | Decision |
|---|----------|----------|
| D1 | Hide private profiles' trips in the rules too? | **No, not now.** Reads stay open to signed-in users and the app hides private profiles. A later change can add a denormalised `author_private` field on trips. |
| D2 | Where does the username → e-mail lookup for login live? | **In the `usernames/{name}` claim**, readable one name at a time without a session, never as a list. Someone who knows a username can therefore learn its e-mail; this is accepted for now and can be fixed later. |
| D3 | Remove the e-mail from `users/{uid}`? | **Yes.** It lives only in Firebase Auth and in the claim. |
| D4 | How is the existing data fixed? | **By hand** (section 5). Accounts without a claim are deleted, except `test`, `test2` and `Pedro`. |

## 10. Follow-ups found during the rollout

- **E-mail change and enumeration protection.** The app changes the e-mail with the deprecated
  `updateEmail`, which Firebase refuses while *Email enumeration protection* is on, so the protection
  was switched off in the console. Cleaner later fix: use `verifyBeforeUpdateEmail` (the change happens
  once the user clicks the link sent to the new address), update the e-mail of the username claim at
  the next sign-in, and switch the protection back on.
- **Read privacy (D1 = B)** and the e-mail lookup through the claim (D2) remain as described in
  section 9.

## 11. Out of scope

Firebase App Check, rate limiting, size limits per field beyond basic type checks, and read privacy
(D1 = B) unless you choose it. They can go into [plan.md](plan.md) section 8.
