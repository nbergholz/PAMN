# firebase

Firestore security rules of Tripping and their tests. The data model they protect is described in
[docs/data-model.md](../docs/data-model.md).

## What is protected

| Path | Rule |
|------|------|
| `user_private/{uid}` | read and write only by its own user |
| `users/{uid}/notifications/{id}` | read and delete only by its user; update only the `read` field (a bool); **no client may create**, only the notify Worker writes them |
| `users`, `trips`, `usernames` | still the temporary **test-mode rule** (`openAccess()`), open to every request until its date |

The notify Worker uses the service account and bypasses the rules.

Rules are OR-combined. A recursive catch-all such as `match /{document=**}` would open the protected
paths again, so the open collections are listed one by one.

## Open task: rules for `users`, `trips` and `usernames`

These collections must get real rules **before the test-mode rule expires**. After that date Firestore
refuses every request to them and the app stops working. The date is set in `openAccess()` in
[firestore.rules](firestore.rules).

Users write to other people's documents, which makes these rules harder than "owner only":

- **Follow / follow request:** the follower changes the other user's `follower_ids` or
  `pending_requests`.
- **Like:** the user changes `liked_by` on someone else's trip.

The rules have to allow the owner to change their own document, and everyone else to add or remove
**only their own uid** in exactly those fields (`request.resource.data.diff(resource.data).affectedKeys()`).
The app writes with `set(…, SetOptions.merge())` in a transaction, so only fields whose value changed
count as affected. `usernames/{username}` may only be claimed together with the caller's own
`users/{uid}`.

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

[test/firestore.rules.test.ts](test/firestore.rules.test.ts) checks that:

- `user_private` is only accessible to its user
- notifications can only be read, marked as read and deleted by their user, and created by no client
- the open collections keep their current access

## Publish

The rules are not deployed with the Firebase CLI. Copy [firestore.rules](firestore.rules) into the
Firebase console (Firestore → Rules) and publish it there. Run `npm test` first.
