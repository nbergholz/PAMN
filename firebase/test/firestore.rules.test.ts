import { readFileSync } from "node:fs";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  type RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  arrayRemove,
  arrayUnion,
  collection,
  deleteDoc,
  deleteField,
  doc,
  getDoc,
  getDocs,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
  type Firestore,
} from "firebase/firestore";
import { afterAll, beforeAll, beforeEach, describe, it } from "vitest";

// Runs against the local emulator only ("demo-" projects never reach Firebase).
let env: RulesTestEnvironment;

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-tripping",
    firestore: { rules: readFileSync("firestore.rules", "utf8") },
  });
});

afterAll(() => env.cleanup());

const profile = (username: string, extra: Record<string, unknown> = {}) => ({
  username,
  realname: username,
  is_private: false,
  follower_ids: [] as string[],
  following_ids: [] as string[],
  pending_requests: [] as string[],
  ...extra,
});

// anna: public, followed by bob. carla: private, dave waits for an answer.
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "users/anna"), profile("anna", { follower_ids: ["bob"] }));
    await setDoc(doc(db, "users/bob"), profile("bob", { following_ids: ["anna"] }));
    await setDoc(doc(db, "users/carla"), profile("carla", { is_private: true, pending_requests: ["dave"] }));
    await setDoc(doc(db, "users/dave"), profile("dave"));
    for (const name of ["anna", "bob", "carla", "dave"]) {
      await setDoc(doc(db, `usernames/${name}`), { uid: name, email: `${name}@example.com` });
    }
    await setDoc(doc(db, "trips/t1"), { name: "Iceland", author_id: "anna", liked_by: [], places: [] });
    await setDoc(doc(db, "user_private/anna"), { fcm_tokens: ["anna-phone"] });
    await setDoc(doc(db, "users/anna/notifications/like_t1_bob"), { type: "LIKE", actor_id: "bob", read: false });
  });
});

const as = (uid: string) => env.authenticatedContext(uid).firestore();
const anonymous = () => env.unauthenticatedContext().firestore();

/** Writes several user documents in one batch, like the app's follow transaction. */
const batchUpdate = (db: Firestore, updates: Record<string, Record<string, unknown>>) => {
  const batch = writeBatch(db);
  for (const [uid, data] of Object.entries(updates)) batch.update(doc(db, `users/${uid}`), data);
  return batch.commit();
};

describe("users: reading", () => {
  it("is allowed for signed-in users only", async () => {
    await assertSucceeds(getDoc(doc(as("dave"), "users/anna")));
    await assertSucceeds(getDocs(query(collection(as("dave"), "users"), where("username", ">=", "a"))));
    await assertFails(getDoc(doc(anonymous(), "users/anna")));
    await assertFails(getDocs(query(collection(anonymous(), "users"), where("username", "==", "anna"))));
  });
});

describe("users: registration", () => {
  const register = (db: Firestore, uid: string, name: string, data = profile(name)) =>
    runTransaction(db, async (txn) => {
      txn.set(doc(db, `usernames/${name}`), { uid, email: `${name}@example.com` });
      txn.set(doc(db, `users/${uid}`), { ...data, created_at: serverTimestamp() });
    });

  it("creates the profile together with its username claim", async () => {
    await assertSucceeds(register(as("erik"), "erik", "erik"));
  });

  it("refuses a profile without a claim, with a taken name or for somebody else", async () => {
    await assertFails(setDoc(doc(as("erik"), "users/erik"), profile("erik")));
    await assertFails(register(as("erik"), "erik", "anna"));
    await assertFails(register(as("erik"), "frank", "frank"));
  });

  it("refuses a profile that starts with followers or an e-mail", async () => {
    await assertFails(register(as("erik"), "erik", "erik", profile("erik", { follower_ids: ["bob"] })));
    await assertFails(register(as("erik"), "erik", "erik", profile("erik", { email: "erik@example.com" })));
  });
});

describe("users: own profile", () => {
  it("lets the owner change name fields, photo and privacy", async () => {
    await assertSucceeds(updateDoc(doc(as("anna"), "users/anna"), { realname: "Anna B.", is_private: true }));
    await assertSucceeds(updateDoc(doc(as("anna"), "users/anna"), { avatar_url: null }));
  });

  it("refuses changes by other users and signed-out clients", async () => {
    await assertFails(updateDoc(doc(as("bob"), "users/anna"), { realname: "hacked" }));
    await assertFails(updateDoc(doc(anonymous(), "users/anna"), { realname: "hacked" }));
    await assertFails(deleteDoc(doc(as("bob"), "users/anna")));
  });

  it("refuses an e-mail in the profile and invented followers or requests", async () => {
    await assertFails(updateDoc(doc(as("anna"), "users/anna"), { email: "anna@example.com" }));
    await assertFails(updateDoc(doc(as("anna"), "users/anna"), { follower_ids: ["bob", "dave"] }));
    await assertFails(updateDoc(doc(as("anna"), "users/anna"), { pending_requests: ["dave"] }));
  });

  it("renames together with the claims, and refuses a rename without a claim", async () => {
    const db = as("anna");
    await assertFails(updateDoc(doc(db, "users/anna"), { username: "annie" }));
    await assertSucceeds(
      runTransaction(db, async (txn) => {
        txn.set(doc(db, "usernames/annie"), { uid: "anna", email: "anna@example.com" });
        txn.delete(doc(db, "usernames/anna"));
        txn.update(doc(db, "users/anna"), { username: "annie" });
      }),
    );
  });
});

describe("users: follows", () => {
  it("follows a public profile when both sides are written together", async () => {
    const db = as("dave");
    await assertSucceeds(
      batchUpdate(db, { dave: { following_ids: ["anna"] }, anna: { follower_ids: ["bob", "dave"] } }),
    );
  });

  it("refuses one-sided follows and adding somebody else", async () => {
    const db = as("dave");
    await assertFails(updateDoc(doc(db, "users/anna"), { follower_ids: arrayUnion("dave") }));
    await assertFails(updateDoc(doc(db, "users/dave"), { following_ids: ["anna"] }));
    await assertFails(
      batchUpdate(db, { dave: { following_ids: ["anna"] }, anna: { follower_ids: ["bob", "dave", "carla"] } }),
    );
  });

  it("refuses following a private profile directly", async () => {
    await assertFails(
      batchUpdate(as("bob"), { bob: { following_ids: ["anna", "carla"] }, carla: { follower_ids: ["bob"] } }),
    );
  });

  it("unfollows by removing only the own uid", async () => {
    const db = as("bob");
    await assertSucceeds(batchUpdate(db, { bob: { following_ids: [] }, anna: { follower_ids: [] } }));
  });

  it("refuses removing another follower", async () => {
    await assertFails(updateDoc(doc(as("dave"), "users/anna"), { follower_ids: arrayRemove("bob") }));
  });
});

describe("users: follow requests", () => {
  it("sends a request to a private profile, but not to a public one", async () => {
    await assertSucceeds(updateDoc(doc(as("bob"), "users/carla"), { pending_requests: ["dave", "bob"] }));
    await assertFails(updateDoc(doc(as("dave"), "users/anna"), { pending_requests: ["dave"] }));
  });

  it("refuses a request in somebody else's name", async () => {
    await assertFails(updateDoc(doc(as("bob"), "users/carla"), { pending_requests: ["dave", "anna"] }));
  });

  it("withdraws the own request only", async () => {
    await assertSucceeds(updateDoc(doc(as("dave"), "users/carla"), { pending_requests: [] }));
    await assertFails(updateDoc(doc(as("bob"), "users/carla"), { pending_requests: [] }));
  });

  it("accepts a request when both sides are written together", async () => {
    const db = as("carla");
    await assertSucceeds(
      batchUpdate(db, {
        carla: { pending_requests: [], follower_ids: ["dave"] },
        dave: { following_ids: ["carla"] },
      }),
    );
  });

  it("refuses accepting a request that does not exist", async () => {
    const db = as("carla");
    await assertFails(
      batchUpdate(db, { carla: { follower_ids: ["bob"] }, bob: { following_ids: ["anna", "carla"] } }),
    );
  });

  it("declines a request", async () => {
    await assertSucceeds(updateDoc(doc(as("carla"), "users/carla"), { pending_requests: [] }));
  });
});

describe("trips", () => {
  it("can be read by signed-in users only", async () => {
    await assertSucceeds(getDoc(doc(as("dave"), "trips/t1")));
    await assertSucceeds(getDocs(query(collection(as("dave"), "trips"), where("author_id", "in", ["anna"]))));
    await assertFails(getDoc(doc(anonymous(), "trips/t1")));
  });

  it("are created by their author only and without likes", async () => {
    await assertSucceeds(setDoc(doc(as("bob"), "trips/t2"), { name: "Japan", author_id: "bob", liked_by: [] }));
    await assertFails(setDoc(doc(as("bob"), "trips/t3"), { name: "Japan", author_id: "anna", liked_by: [] }));
    await assertFails(setDoc(doc(as("bob"), "trips/t4"), { name: "Japan", author_id: "bob", liked_by: ["dave"] }));
  });

  it("allow the photo to be stored before the rest of a new trip", async () => {
    const db = as("bob");
    await assertSucceeds(setDoc(doc(db, "trips/t5"), { author_id: "bob", photo_blobs: {} }, { merge: true }));
    await assertSucceeds(setDoc(doc(db, "trips/t5"), { name: "Japan", author_id: "bob", liked_by: [] }, { merge: true }));
  });

  it("are edited and deleted by their author only", async () => {
    await assertSucceeds(updateDoc(doc(as("anna"), "trips/t1"), { name: "Iceland 2026", photo_blobs: deleteField() }));
    await assertFails(updateDoc(doc(as("anna"), "trips/t1"), { author_id: "bob" }));
    await assertFails(updateDoc(doc(as("bob"), "trips/t1"), { name: "hacked" }));
    await assertFails(deleteDoc(doc(as("bob"), "trips/t1")));
    await assertSucceeds(deleteDoc(doc(as("anna"), "trips/t1")));
  });

  it("can be liked and unliked by anybody, with the own uid only", async () => {
    await assertSucceeds(updateDoc(doc(as("bob"), "trips/t1"), { liked_by: ["bob"] }));
    await assertSucceeds(updateDoc(doc(as("bob"), "trips/t1"), { liked_by: [] }));
    await assertFails(updateDoc(doc(as("bob"), "trips/t1"), { liked_by: ["dave"] }));
    await assertFails(updateDoc(doc(as("anna"), "trips/t1"), { liked_by: ["dave"] }));
    await assertFails(updateDoc(doc(as("bob"), "trips/t1"), { liked_by: ["bob"], name: "x" }));
  });
});

describe("usernames", () => {
  it("can be read one name at a time without a session, never as a list", async () => {
    await assertSucceeds(getDoc(doc(anonymous(), "usernames/anna")));
    await assertFails(getDocs(collection(anonymous(), "usernames")));
    await assertFails(getDocs(collection(as("dave"), "usernames")));
  });

  it("cannot be claimed for a name the profile does not have", async () => {
    await assertFails(setDoc(doc(as("dave"), "usernames/davey"), { uid: "dave", email: "dave@example.com" }));
    await assertFails(setDoc(doc(as("dave"), "usernames/erik"), { uid: "erik", email: "erik@example.com" }));
  });

  it("lets the owner update the e-mail and delete the claim", async () => {
    await assertSucceeds(setDoc(doc(as("dave"), "usernames/dave"), { uid: "dave", email: "new@example.com" }));
    await assertFails(setDoc(doc(as("bob"), "usernames/dave"), { uid: "bob", email: "bob@example.com" }));
    await assertFails(deleteDoc(doc(as("bob"), "usernames/dave")));
    await assertSucceeds(deleteDoc(doc(as("dave"), "usernames/dave")));
  });
});

describe("account deletion", () => {
  it("removes the own traces and documents", async () => {
    const db = as("bob");
    await env.withSecurityRulesDisabled(async (context) => {
      await updateDoc(doc(context.firestore(), "trips/t1"), { liked_by: ["bob"] });
      await updateDoc(doc(context.firestore(), "users/carla"), { pending_requests: ["dave", "bob"] });
      await setDoc(doc(context.firestore(), "trips/tb"), { name: "Bob's", author_id: "bob", liked_by: [] });
    });
    await assertSucceeds(deleteDoc(doc(db, "trips/tb")));
    await assertSucceeds(updateDoc(doc(db, "trips/t1"), { liked_by: arrayRemove("bob") }));
    await assertSucceeds(updateDoc(doc(db, "users/anna"), { follower_ids: arrayRemove("bob") }));
    await assertSucceeds(updateDoc(doc(db, "users/carla"), { pending_requests: arrayRemove("bob") }));
    await assertSucceeds(deleteDoc(doc(db, "usernames/bob")));
    await assertSucceeds(deleteDoc(doc(db, "users/bob")));
  });

  it("removes the own uid from the following list of a follower", async () => {
    await assertSucceeds(updateDoc(doc(as("anna"), "users/bob"), { following_ids: arrayRemove("anna") }));
  });
});

describe("user_private", () => {
  it("is readable and writable by its user only", async () => {
    await assertSucceeds(getDoc(doc(as("anna"), "user_private/anna")));
    await assertSucceeds(setDoc(doc(as("anna"), "user_private/anna"), { fcm_tokens: ["new-phone"] }));

    await assertFails(getDoc(doc(as("bob"), "user_private/anna")));
    await assertFails(setDoc(doc(as("bob"), "user_private/anna"), { fcm_tokens: ["bob-phone"] }));
    await assertFails(getDoc(doc(anonymous(), "user_private/anna")));
  });
});

describe("users/{uid}/notifications", () => {
  const entry = "users/anna/notifications/like_t1_bob";

  it("can be read by its user only", async () => {
    await assertSucceeds(getDoc(doc(as("anna"), entry)));
    await assertFails(getDoc(doc(as("bob"), entry)));
  });

  it("cannot be created by any app user, only by the notify Worker", async () => {
    const forged = "users/anna/notifications/like_t2_bob";
    await assertFails(setDoc(doc(as("bob"), forged), { type: "LIKE", actor_id: "bob", read: false }));
    await assertFails(setDoc(doc(as("anna"), forged), { type: "LIKE", actor_id: "bob", read: false }));
  });

  it("lets its user change the read flag and nothing else", async () => {
    await assertSucceeds(updateDoc(doc(as("anna"), entry), { read: true }));
    await assertFails(updateDoc(doc(as("anna"), entry), { actor_id: "eve" }));
    await assertFails(updateDoc(doc(as("anna"), entry), { read: "yes" }));
    await assertFails(updateDoc(doc(as("bob"), entry), { read: true }));
  });

  it("can be deleted by its user only", async () => {
    await assertFails(deleteDoc(doc(as("bob"), entry)));
    await assertSucceeds(deleteDoc(doc(as("anna"), entry)));
  });
});
