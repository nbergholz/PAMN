# firebase

Firestore security rules of Tripping and their tests. The data model they protect is described in
[docs/data-model.md](../docs/data-model.md).

## What is protected

| Path | Rule |
|------|------|
| `users/{uid}` | read by signed-in users; created by its owner together with the username claim, without followers and without an e-mail; the owner edits it, but followers only join by accepting a request and following a public profile writes both sides together; other users may only add or remove **their own uid** in `follower_ids` (follow a public profile, unfollow), `pending_requests` (follow request to a private profile, withdraw) or `following_ids` (accept a request, account clean-up); deleted by its owner |
| `trips/{tripId}` | read by signed-in users; created by its author (`author_id` = caller) without likes, also as the first photo write of a new trip; edited and deleted by its author, who cannot change `author_id`; everybody else may only add or remove their own uid in `liked_by` |
| `usernames/{username}` | `{ uid, email }`; **get** without a session (login and password reset by username), never **list**; created only when the caller's profile has that name after the same transaction; updated (e-mail) and deleted by its owner |
| `user_private/{uid}` | read and write only by its own user |
| `users/{uid}/notifications/{id}` | read and delete only by its user; update only the `read` field (a bool); **no client may create**, only the notify Worker writes them |

Every other path is closed. The notify Worker uses the service account and bypasses the rules.

Several rules compare a document before and after the write
(`request.resource.data.diff(resource.data).affectedKeys()`) and check the other side of a follow with
`getAfter()`. The app therefore writes **only the fields that changed** (`changedFields` in
`AppDataRepository.kt`) and writes both sides of a follow in one transaction.

There is no recursive catch-all such as `match /{document=**}`: rules are OR-combined, so it would open
every protected path again.

## Firebase Auth setting

**Email enumeration protection** must stay **off** (Firebase console → Authentication → Settings →
User actions). The app changes the e-mail in one step with `updateEmail`, which Firebase refuses while
the protection is on, so the e-mail change in Settings would always fail.

## Composite index

The feed and profile queries need this index. It was created by hand in the Firebase console and is not
deployed from this folder:

```
Collection: trips
Fields:     author_id  Ascending
            created_at Descending
```

## Test

The tests run against the **local Firestore emulator** (project `demo-tripping`, never the real
project) and need Java:

```bash
cd firebase
npm install
npm test
```

[test/firestore.rules.test.ts](test/firestore.rules.test.ts) has one allowed and one refused case for
every rule above: registration, own profile and rename, follow and unfollow, follow requests (send,
withdraw, accept, decline), trips (create, photo first, edit, delete, like), username claims, the clean-up
of "Delete account", `user_private` and the notifications.

## Publish

The rules are not deployed with the Firebase CLI. Copy [firestore.rules](firestore.rules) into the
Firebase console (Firestore → Rules) and publish it there. Run `npm test` first.
