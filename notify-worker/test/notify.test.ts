import { beforeEach, describe, expect, it } from "vitest";
import type { SendResult } from "../src/fcm";
import type { Doc } from "../src/firestore";
import { type Deps, ForbiddenError, handleEvent, MAX_SENDS, parseEvent } from "../src/notify";

const NOW = new Date("2026-11-17T10:00:00Z");

/** In-memory Firestore, FCM and KV. Reads return only the requested fields, like a field mask. */
class FakeDeps implements Deps {
  docs = new Map<string, Doc>();
  requestedFields = new Set<string>();
  written = new Map<string, Doc>();
  sent: { token: string; data: Record<string, string> }[] = [];
  removed = new Map<string, string[]>();
  results = new Map<string, SendResult>();
  private claimed = new Set<string>();

  async getAll(paths: string[], fields: string[]) {
    fields.forEach((field) => this.requestedFields.add(field));
    return paths.map((path) => {
      const doc = this.docs.get(path);
      return doc ? Object.fromEntries(Object.entries(doc).filter(([key]) => fields.includes(key))) : null;
    });
  }
  async setAll(docs: { path: string; data: Doc }[]) {
    docs.forEach(({ path, data }) => this.written.set(path, data));
  }
  async removeTokens(tokensByUser: Map<string, string[]>) {
    tokensByUser.forEach((tokens, userId) => this.removed.set(userId, tokens));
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
  deps.docs.set("users/anna", {
    username: "anna", pending_requests: ["bob"], follower_ids: ["bob", "carl"], avatar_photo: "<blob>",
  });
  deps.docs.set("users/bob", { username: "bob", avatar_photo: "<blob>" });
  deps.docs.set("user_private/anna", { fcm_tokens: ["anna-phone"] });
  deps.docs.set("user_private/bob", { fcm_tokens: ["bob-phone"] });
  deps.docs.set("user_private/carl", { fcm_tokens: ["carl-phone"] });
  deps.docs.set("trips/t1", {
    name: "Iceland",
    author_id: "anna",
    liked_by: ["bob", "anna"],
    places: [{ name: "Reykjavik" }, { name: "Vik" }],
    photo_blobs: { p1: "<blob>" },
  });
});

describe("parseEvent", () => {
  it("accepts the known events", () => {
    expect(parseEvent({ type: "LIKE", tripId: "t1" })).toEqual({ type: "LIKE", tripId: "t1" });
    expect(parseEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }))
      .toEqual({ type: "FOLLOW_REQUEST", targetUserId: "anna" });
    expect(parseEvent({ type: "NEW_TRIP", tripId: "t1" })).toEqual({ type: "NEW_TRIP", tripId: "t1" });
    expect(parseEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 }))
      .toEqual({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 });
  });

  it("rejects unknown types, missing fields, bad indexes and ids with path characters", () => {
    expect(parseEvent({ type: "SPAM", tripId: "t1" })).toBeNull();
    expect(parseEvent({ type: "LIKE" })).toBeNull();
    expect(parseEvent({ type: "LIKE", tripId: "../users/anna" })).toBeNull();
    expect(parseEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: -1 })).toBeNull();
    expect(parseEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: "1" })).toBeNull();
    expect(parseEvent(null)).toBeNull();
  });
});

it("never reads the photo blobs of trips and users", async () => {
  await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);
  await handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 }, "anna", deps);
  expect(deps.requestedFields).not.toContain("photo_blobs");
  expect(deps.requestedFields).not.toContain("avatar_photo");
});

describe("LIKE", () => {
  it("stores the activity entry and pushes it to the trip author", async () => {
    await handleEvent({ type: "LIKE", tripId: "t1" }, "bob", deps);

    expect(deps.written.get("users/anna/notifications/like_t1_bob")).toEqual({
      type: "LIKE", actor_id: "bob", actor_name: "bob", trip_id: "t1", trip_name: "Iceland", created_at: NOW, read: false,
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
    expect(deps.removed).toEqual(new Map([["anna", ["old-phone"]]]));
  });
});

describe("FOLLOW_REQUEST", () => {
  it("pushes a pending request to the profile owner", async () => {
    await handleEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }, "bob", deps);

    expect(deps.written.get("users/anna/notifications/followRequest_bob")).toEqual({
      type: "FOLLOW_REQUEST", actor_id: "bob", actor_name: "bob", created_at: NOW, read: false,
    });
    expect(deps.sent.map((s) => s.data)).toEqual([{ type: "FOLLOW_REQUEST", actor_id: "bob", actor_name: "bob" }]);
  });

  it("refuses a request that is not pending", async () => {
    await expect(handleEvent({ type: "FOLLOW_REQUEST", targetUserId: "anna" }, "eve", deps))
      .rejects.toThrow(ForbiddenError);
    expect(deps.sent).toEqual([]);
  });
});

describe("NEW_TRIP", () => {
  it("notifies every follower of the author", async () => {
    await handleEvent({ type: "NEW_TRIP", tripId: "t1" }, "anna", deps);

    expect(deps.written.get("users/carl/notifications/trip_t1")).toEqual({
      type: "NEW_TRIP", actor_id: "anna", actor_name: "anna", trip_id: "t1", trip_name: "Iceland",
      created_at: NOW, read: false,
    });
    expect(deps.sent.map((s) => s.token)).toEqual(["bob-phone", "carl-phone"]);
    expect(deps.sent[0].data).toEqual({
      type: "NEW_TRIP", actor_id: "anna", actor_name: "anna", trip_id: "t1", trip_name: "Iceland",
    });
  });

  it("refuses a trip of somebody else", async () => {
    await expect(handleEvent({ type: "NEW_TRIP", tripId: "t1" }, "bob", deps)).rejects.toThrow(ForbiddenError);
    expect(deps.sent).toEqual([]);
  });

  it("skips the push of followers who switched new trips off", async () => {
    deps.docs.set("user_private/carl", { fcm_tokens: ["carl-phone"], notification_prefs: { new_trips: false } });
    await handleEvent({ type: "NEW_TRIP", tripId: "t1" }, "anna", deps);
    expect(deps.written.size).toBe(2);
    expect(deps.sent.map((s) => s.token)).toEqual(["bob-phone"]);
  });

  it(`sends at most ${MAX_SENDS} pushes per event`, async () => {
    const followers = Array.from({ length: MAX_SENDS + 5 }, (_, i) => `f${i}`);
    deps.docs.set("users/anna", { username: "anna", follower_ids: followers });
    followers.forEach((id) => deps.docs.set(`user_private/${id}`, { fcm_tokens: [`${id}-phone`] }));

    await handleEvent({ type: "NEW_TRIP", tripId: "t1" }, "anna", deps);

    expect(deps.written.size).toBe(followers.length);
    expect(deps.sent).toHaveLength(MAX_SENDS);
  });
});

describe("NEW_STOP", () => {
  it("notifies the followers with the name of the new stop", async () => {
    await handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 }, "anna", deps);

    expect(deps.written.get("users/bob/notifications/stop_t1_1")).toEqual({
      type: "NEW_STOP", actor_id: "anna", actor_name: "anna", trip_id: "t1", trip_name: "Iceland",
      place_index: 1, place_name: "Vik", created_at: NOW, read: false,
    });
    expect(deps.sent[0].data).toEqual({
      type: "NEW_STOP", actor_id: "anna", actor_name: "anna",
      trip_id: "t1", trip_name: "Iceland", place_index: "1", place_name: "Vik",
    });
  });

  it("refuses a stop that does not exist or a trip of somebody else", async () => {
    await expect(handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 5 }, "anna", deps))
      .rejects.toThrow(ForbiddenError);
    await expect(handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 }, "bob", deps))
      .rejects.toThrow(ForbiddenError);
  });

  it("sends one push for several stops added in a row", async () => {
    await handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 0 }, "anna", deps);
    await handleEvent({ type: "NEW_STOP", tripId: "t1", placeIndex: 1 }, "anna", deps);
    expect(deps.sent).toHaveLength(2);
    expect(new Set(deps.sent.map((s) => s.data.place_index))).toEqual(new Set(["0"]));
  });
});
