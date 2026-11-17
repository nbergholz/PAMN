import type { SendResult } from "./fcm";
import type { Doc } from "./firestore";

export type NotifyEvent =
  | { type: "LIKE"; tripId: string }
  | { type: "FOLLOW_REQUEST"; targetUserId: string };

/** Everything the event handling needs from Firestore, FCM and KV; tests pass fakes. */
export interface Deps {
  getAll(paths: string[]): Promise<(Doc | null)[]>;
  set(path: string, data: Doc): Promise<void>;
  removeTokens(userId: string, tokens: string[]): Promise<void>;
  send(token: string, data: Record<string, string>): Promise<SendResult>;
  /** True the first time [key] is claimed within the dedupe window. */
  claimOnce(key: string): Promise<boolean>;
  now(): Date;
}

/** The reported event cannot be found in Firestore. */
export class ForbiddenError extends Error {}

/** Who gets notified about an event, and what the notification carries. */
interface Target {
  recipientId: string;
  notificationId: string;
  prefKey: "likes" | "follow_requests";
  fields: Doc;
  data: Record<string, string>;
}

/** Firestore auto ids and Auth uids; also keeps ids from escaping their collection. */
const ID = /^[A-Za-z0-9_-]{1,128}$/;

/** The event of a request body, or null when the body is malformed. */
export function parseEvent(body: unknown): NotifyEvent | null {
  const { type, tripId, targetUserId } = (body ?? {}) as Record<string, unknown>;
  const isId = (value: unknown): value is string => typeof value === "string" && ID.test(value);
  if (type === "LIKE" && isId(tripId)) return { type, tripId };
  if (type === "FOLLOW_REQUEST" && isId(targetUserId)) return { type, targetUserId };
  return null;
}

/**
 * Checks that [actorId] really caused [event], stores the activity entry of
 * the recipient and pushes it to their devices (unless they turned that type
 * off). Own actions and repeats within the dedupe window send nothing.
 */
export async function handleEvent(event: NotifyEvent, actorId: string, deps: Deps): Promise<void> {
  const target = event.type === "LIKE"
    ? await likeTarget(event.tripId, actorId, deps)
    : await followRequestTarget(event.targetUserId, actorId, deps);
  const { recipientId, notificationId } = target;
  if (recipientId === actorId) return;
  if (!(await deps.claimOnce(`${recipientId}:${notificationId}`))) return;

  const [privateDoc, actor] = await deps.getAll([`user_private/${recipientId}`, `users/${actorId}`]);
  await deps.set(`users/${recipientId}/notifications/${notificationId}`, {
    type: event.type,
    actor_id: actorId,
    ...target.fields,
    created_at: deps.now(),
    read: false,
  });

  const prefs = (privateDoc?.notification_prefs ?? {}) as Record<string, unknown>;
  if (prefs[target.prefKey] === false) return;

  const tokens = stringList(privateDoc?.fcm_tokens);
  const data = { type: event.type, actor_id: actorId, actor_name: String(actor?.username ?? ""), ...target.data };
  const results = await Promise.all(tokens.map((token) => deps.send(token, data)));
  const invalid = tokens.filter((_, i) => results[i] === "invalid-token");
  if (invalid.length > 0) await deps.removeTokens(recipientId, invalid);
}

async function likeTarget(tripId: string, actorId: string, deps: Deps): Promise<Target> {
  const [trip] = await deps.getAll([`trips/${tripId}`]);
  if (!trip || !stringList(trip.liked_by).includes(actorId)) throw new ForbiddenError();
  return {
    recipientId: String(trip.author_id),
    notificationId: `like_${tripId}_${actorId}`,
    prefKey: "likes",
    fields: { trip_id: tripId },
    data: { trip_id: tripId, trip_name: String(trip.name ?? "") },
  };
}

async function followRequestTarget(targetUserId: string, actorId: string, deps: Deps): Promise<Target> {
  const [target] = await deps.getAll([`users/${targetUserId}`]);
  if (!target || !stringList(target.pending_requests).includes(actorId)) throw new ForbiddenError();
  return {
    recipientId: targetUserId,
    notificationId: `followRequest_${actorId}`,
    prefKey: "follow_requests",
    fields: {},
    data: {},
  };
}

function stringList(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((item): item is string => typeof item === "string") : [];
}
