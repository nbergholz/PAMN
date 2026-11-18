import { readFileSync } from "node:fs";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
  type RulesTestEnvironment,
} from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, setDoc, updateDoc } from "firebase/firestore";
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

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, "users/anna"), { username: "anna" });
    await setDoc(doc(db, "user_private/anna"), { fcm_tokens: ["anna-phone"] });
    await setDoc(doc(db, "users/anna/notifications/like_t1_bob"), { type: "LIKE", actor_id: "bob", read: false });
  });
});

const as = (uid: string) => env.authenticatedContext(uid).firestore();
const anonymous = () => env.unauthenticatedContext().firestore();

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

describe("existing collections", () => {
  // Fails on purpose from 2026-12-03, when the test-mode rule of these collections expires.
  it("keep their current open access", async () => {
    await assertSucceeds(getDoc(doc(anonymous(), "users/anna")));
    await assertSucceeds(setDoc(doc(as("bob"), "trips/t1"), { name: "Iceland", author_id: "bob" }));
    await assertSucceeds(getDoc(doc(anonymous(), "usernames/anna")));
  });
});
