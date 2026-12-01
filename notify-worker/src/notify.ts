import type { SendResult } from "./fcm";
import type { Doc } from "./firestore";

export type NotifyEvent =
  | { type: "LIKE"; tripId: string }
  | { type: "FOLLOW_REQUEST"; targetUserId: string }
  | { type: "NEW_TRIP"; tripId: string }
  | { type: "NEW_STOP"; tripId: string; placeIndex: number };

/** Everything the event handling needs from Firestore, FCM and KV; tests pass fakes. */
export interface Deps {
  /** Reads only [fields] of the documents at [paths]; missing documents are null. */
  getAll(paths: string[], fields: string[]): Promise<(Doc | null)[]>;
  setAll(docs: { path: string; data: Doc }[]): Promise<void>;
  /** Removes invalid FCM tokens, keyed by user id. */
  removeTokens(tokensByUser: Map<string, string[]>): Promise<void>;
  send(token: string, data: Record<string, string>): Promise<SendResult>;
  /** True the first time [key] is claimed within [ttlSeconds]. */
  claimOnce(key: string, ttlSeconds: number): Promise<boolean>;
  now(): Date;
}

/** The reported event cannot be found in Firestore. */
export class ForbiddenError extends Error {}

/**
 * Most pushes one event may send: the Cloudflare free plan allows 50
 * subrequests per request, and about 6 of them go to OAuth and Firestore.
 */
export const MAX_SENDS = 40;

const HOUR = 60 * 60;

/** Who gets notified about an event, and what the notification carries. */
interface Target {
  recipientIds: string[];
  notificationId: string;
  prefKey: "likes" | "follow_requests" | "new_trips";
  /** Repeats of the event within [dedupeSeconds] send nothing. */
  dedupeKey: string;
  dedupeSeconds: number;
  /** Stored in the activity entry and sent as push data (as strings). */
  details: Record<string, string>;
}

/** Only these fields are read; documents also hold photo blobs of up to 1 MiB. */
const TRIP_FIELDS = ["author_id", "name", "liked_by", "places"];
const RECIPIENT_FIELDS = ["fcm_tokens", "notification_prefs", "username"];

/** Firestore auto ids and Auth uids; also keeps ids from escaping their collection. */
const ID = /^[A-Za-z0-9_-]{1,128}$/;

/** The event of a request body, or null when the body is malformed. */
export function parseEvent(body: unknown): NotifyEvent | null {
  const { type, tripId, targetUserId, placeIndex } = (body ?? {}) as Record<string, unknown>;
  const isId = (value: unknown): value is string => typeof value === "string" && ID.test(value);
  if ((type === "LIKE" || type === "NEW_TRIP") && isId(tripId)) return { type, tripId };
  if (type === "FOLLOW_REQUEST" && isId(targetUserId)) return { type, targetUserId };
  if (type === "NEW_STOP" && isId(tripId) && Number.isInteger(placeIndex) && (placeIndex as number) >= 0) {
    return { type, tripId, placeIndex: placeIndex as number };
  }
  return null;
}

/**
 * Checks that [actorId] really caused [event], stores the activity entry of
 * every recipient and pushes it to their devices (unless they turned that
 * type off). Own actions and repeats within the dedupe window send nothing.
 */
export async function handleEvent(event: NotifyEvent, actorId: string, deps: Deps): Promise<void> {
  const target = await targetOf(event, actorId, deps);
  const recipients = target.recipientIds.filter((id) => id !== actorId);
  if (recipients.length === 0) return;
  if (!(await deps.claimOnce(target.dedupeKey, target.dedupeSeconds))) return;

  const [actor, ...privateDocs] = await deps.getAll(
    [`users/${actorId}`, ...recipients.map((id) => `user_private/${id}`)],
    RECIPIENT_FIELDS,
  );
  // Names are stored with the entry, so the activity list needs no extra reads.
  const data = { type: event.type, actor_id: actorId, actor_name: String(actor?.username ?? ""), ...target.details };
  const createdAt = deps.now();
  await deps.setAll(recipients.map((id) => ({
    path: `users/${id}/notifications/${target.notificationId}`,
    data: { ...data, ...indexField(event), created_at: createdAt, read: false },
  })));

  const devices = recipients.flatMap((userId, i) => {
    const privateDoc = privateDocs[i];
    const prefs = (privateDoc?.notification_prefs ?? {}) as Record<string, unknown>;
    if (prefs[target.prefKey] === false) return [];
    return stringList(privateDoc?.fcm_tokens).map((token) => ({ userId, token }));
  });
  if (devices.length > MAX_SENDS) console.warn(`${event.type}: ${devices.length - MAX_SENDS} devices skipped`);

  const sent = devices.slice(0, MAX_SENDS);
  const results = await Promise.all(sent.map(({ token }) => deps.send(token, data)));
  const invalid = new Map<string, string[]>();
  sent.forEach(({ userId, token }, i) => {
    if (results[i] === "invalid-token") invalid.set(userId, [...(invalid.get(userId) ?? []), token]);
  });
  if (invalid.size > 0) await deps.removeTokens(invalid);
}

async function targetOf(event: NotifyEvent, actorId: string, deps: Deps): Promise<Target> {
  switch (event.type) {
    case "LIKE": {
      const trip = await tripOf(event.tripId, deps);
      if (!stringList(trip.liked_by).includes(actorId)) throw new ForbiddenError();
      return {
        recipientIds: [String(trip.author_id)],
        notificationId: `like_${event.tripId}_${actorId}`,
        prefKey: "likes",
        dedupeKey: `like:${event.tripId}:${actorId}`,
        dedupeSeconds: HOUR,
        details: { trip_id: event.tripId, trip_name: String(trip.name ?? "") },
      };
    }
    case "FOLLOW_REQUEST": {
      const [target] = await deps.getAll([`users/${event.targetUserId}`], ["pending_requests"]);
      if (!target || !stringList(target.pending_requests).includes(actorId)) throw new ForbiddenError();
      return {
        recipientIds: [event.targetUserId],
        notificationId: `followRequest_${actorId}`,
        prefKey: "follow_requests",
        dedupeKey: `follow:${event.targetUserId}:${actorId}`,
        dedupeSeconds: HOUR,
        details: {},
      };
    }
    case "NEW_TRIP": {
      const { trip, followers } = await ownTripAndFollowers(event.tripId, actorId, deps);
      return {
        recipientIds: followers,
        notificationId: `trip_${event.tripId}`,
        prefKey: "new_trips",
        dedupeKey: `trip:${event.tripId}`,
        dedupeSeconds: HOUR,
        details: { trip_id: event.tripId, trip_name: String(trip.name ?? "") },
      };
    }
    case "NEW_STOP": {
      const { trip, followers } = await ownTripAndFollowers(event.tripId, actorId, deps);
      const place = (trip.places as Doc[] | undefined)?.[event.placeIndex];
      if (!place) throw new ForbiddenError();
      return {
        recipientIds: followers,
        notificationId: `stop_${event.tripId}_${event.placeIndex}`,
        prefKey: "new_trips",
        // Several stops added in a row produce one push per trip.
        dedupeKey: `stop:${event.tripId}`,
        dedupeSeconds: 10 * 60,
        details: {
          trip_id: event.tripId,
          trip_name: String(trip.name ?? ""),
          place_index: String(event.placeIndex),
          place_name: String(place.name ?? ""),
        },
      };
    }
  }
}

async function tripOf(tripId: string, deps: Deps): Promise<Doc> {
  const [trip] = await deps.getAll([`trips/${tripId}`], TRIP_FIELDS);
  if (!trip) throw new ForbiddenError();
  return trip;
}

/** The trip and the followers of its author, who must be [actorId]. */
async function ownTripAndFollowers(tripId: string, actorId: string, deps: Deps) {
  const [trip, author] = await deps.getAll([`trips/${tripId}`, `users/${actorId}`], [...TRIP_FIELDS, "follower_ids"]);
  if (!trip || trip.author_id !== actorId) throw new ForbiddenError();
  return { trip, followers: stringList(author?.follower_ids) };
}

/** The stop index as a number field of the activity entry (push data only carries strings). */
function indexField(event: NotifyEvent): Doc {
  return event.type === "NEW_STOP" ? { place_index: event.placeIndex } : {};
}

function stringList(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string") : [];
}
