import { beforeEach, describe, expect, it } from "vitest";
import type { SendResult } from "../src/fcm";
import type { Doc } from "../src/firestore";
import { type Deps, ForbiddenError, handleEvent, parseEvent } from "../src/notify";

const NOW = new Date("2026-11-17T10:00:00Z");

/** In-memory Firestore, FCM and KV. */
class FakeDeps implements Deps {
  docs = new Map<string, Doc>();
  written = new Map<string, Doc>();
  sent: { token: string; data: Record<string, string> }[] = [];
  removed: { userId: string; tokens: string[] }[] = [];
  results = new Map<string, SendResult>();
  private claimed = new Set<string>();

  async getAll(paths: string[]) {
    return paths.map((path) => this.docs.get(path) ?? null);
  }
  async set(path: string, data: Doc) {
    this.written.set(path, data);
  }
  async removeTokens(userId: string, tokens: string[]) {
    this.removed.push({ userId, tokens });
  }
  async send(token: string, data: Record<string, string>) {
    this.sent.push({ token, data });
    return this.results.get(token) ?? "sent";
  }
  async claimOnce(key: string) {
    if (this.claimed.has(key)) return false;
    this.claimed.add(key);
    return true;
  }
  now() {
    return NOW;
  }
}

let deps: FakeDeps;

beforeEach(() => {
  deps = new FakeDeps();
  deps.docs.set("users/anna", { username: "anna", pending_requests: ["bob"] });
  deps.docs.set("users/bob", { username: "bob" });
  deps.docs.set("user_private/anna", { fcm_tokens: ["anna-phone"] });
  deps.docs.set("trips/t1", { name: "Iceland", author_id: "anna", liked_by: ["bob", "anna"] });
});

describe("parseEvent", () => {
  it("accepts the known events", () => {
    expect(parseEvent({ type: "LIKE", tripId: "t1" })).toEqual({ type: "LIKE", tripId: "t1" });
    expect(parseEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }))
      .toEqual({ type: "FOLLOW_REQUEST", targetUserId: "anna" });
  });

  it("rejects unknown types, missing fields and ids with path characters", () => {
    expect(parseEvent({ type: "SPAM", tripId: "t1" })).toBeNull();
    expect(parseEvent({ type: "LIKE" })).toBeNull();
    expect(parseEvent({ type: "LIKE", tripId: "../users/anna" })).toBeNull();
    expect(parseEvent(null)).toBeNull();
  });
});

describe("LIKE", () => {
  it("stores the activity entry and pushes it to the trip author", async () => {
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);

    expect(deps.written.get("users/anna/notifications/like_t1_bob")).toEqual({
      type: "LIKE", actor_id: "bob", trip_id: "t1", created_at: NOW, read: false,
    });
    expect(deps.sent).toEqual([{
      token: "anna-phone",
      data: { type: "LIKE", actor_id: "bob", actor_name: "bob", trip_id: "t1", trip_name: "Iceland" },
    }]);
  });

  it("refuses a like that is not stored on the trip", async () => {
    await expect(handleEvent({ type: "LIKE", tripId: "t1" }, "eve", deps)).rejects.toThrow(ForbiddenError);
    await expect(handleEvent({ type: "LIKE", tripId: "gone" }, "bob", deps)).rejects.toThrow(ForbiddenError);
    expect(deps.sent).toEqual([]);
  });

  it("ignores likes on own trips", async () => {
    await handleEvent({ type: "LIKE", tripId: "t1" }, "anna", deps);
    expect(deps.written.size).toBe(0);
    expect(deps.sent).toEqual([]);
  });

  it("sends a repeated like only once", async () => {
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);
    expect(deps.sent).toHaveLength(1);
  });

  it("keeps the activity entry but sends no push when likes are switched off", async () => {
    deps.docs.set("user_private/anna", { fcm_tokens: ["anna-phone"], notification_prefs: { likes: false } });
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);
    expect(deps.written.size).toBe(1);
    expect(deps.sent).toEqual([]);
  });

  it("removes tokens that FCM reports as unregistered", async () => {
    deps.docs.set("user_private/anna", { fcm_tokens: ["old-phone", "anna-phone"] });
    deps.results.set("old-phone", "invalid-token");
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);
    expect(deps.removed).toEqual([{ userId: "anna", tokens: ["old-phone"] }]);
  });
});

describe("FOLLOW_REQUEST", () => {
  it("pushes a pending request to the profile owner", async () => {
    await handleEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }, "bob", deps);

    expect(deps.written.get("users/anna/notifications/followRequest_bob")).toEqual({
      type: "FOLLOW_REQUEST", actor_id: "bob", created_at: NOW, read: false,
    });
    expect(deps.sent.map((s) => s.data)).toEqual([{ type: "FOLLOW_REQUEST", actor_id: "bob", actor_name: "bob" }]);
  });

  it("refuses a request that is not pending", async () => {
    await expect(handleEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }, "eve", deps))
      .rejects.toThrow(ForbiddenError);
    expect(deps.sent).toEqual([]);
  });
});
