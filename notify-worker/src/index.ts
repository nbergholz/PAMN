import { verifyIdToken } from "./auth";
import { sendData } from "./fcm";
import { Firestore } from "./firestore";
import { accessToken } from "./google";
import { type Deps, ForbiddenError, handleEvent, parseEvent } from "./notify";

export interface Env {
  PROJECT_ID: string;
  SERVICE_ACCOUNT: string;
  DEDUPE: KVNamespace;
}

/**
 * POST /notify with `Authorization: Bearer <Firebase ID token>` and a JSON
 * event body. 202: handled (also when nothing had to be sent), 400: bad body,
 * 401: invalid token, 403: the event does not exist in Firestore.
 */
export default {
  async fetch(request, env): Promise<Response> {
    if (new URL(request.url).pathname !== "/notify") return status(404);
    if (request.method !== "POST") return status(405);

    const idToken = request.headers.get("authorization")?.match(/^Bearer (.+)$/)?.[1];
    const actorId = idToken ? await verifyIdToken(idToken, env.PROJECT_ID) : null;
    if (!actorId) return status(401);

    const event = parseEvent(await request.json().catch(() => null));
    if (!event) return status(400);

    try {
      await handleEvent(event, actorId, await dependencies(env));
      return status(202);
    } catch (error) {
      if (error instanceof ForbiddenError) return status(403);
      throw error;
    }
  },
} satisfies ExportedHandler<Env>;

async function dependencies(env: Env): Promise<Deps> {
  const token = await accessToken(env.SERVICE_ACCOUNT);
  const firestore = new Firestore(env.PROJECT_ID, token);
  return {
    getAll: (paths, fields) => firestore.getAll(paths, fields),
    setAll: (docs) => firestore.setAll(docs),
    removeTokens: (tokensByUser) => firestore.removeFromArrays(
      "fcm_tokens",
      [...tokensByUser].map(([userId, values]) => ({ path: `user_private/${userId}`, values })),
    ),
    send: (deviceToken, data) => sendData(env.PROJECT_ID, token, deviceToken, data),
    claimOnce: async (key, ttlSeconds) => {
      if (await env.DEDUPE.get(key)) return false;
      await env.DEDUPE.put(key, "1", { expirationTtl: ttlSeconds });
      return true;
    },
    now: () => new Date(),
  };
}

function status(code: number): Response {
  return new Response(null, { status: code });
}
