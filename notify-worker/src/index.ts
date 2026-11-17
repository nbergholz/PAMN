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

/** How long a repeated event (like / unlike / like) stays silent. */
const DEDUPE_TTL_SECONDS = 60 * 60;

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
    getAll: (paths) => firestore.getAll(paths),
    set: (path, data) => firestore.set(path, data),
    removeTokens: (userId, tokens) => firestore.removeFromArray(`user_private/${userId}`, "fcm_tokens", tokens),
    send: (deviceToken, data) => sendData(env.PROJECT_ID, token, deviceToken, data),
    claimOnce: async (key) => {
      if (await env.DEDUPE.get(key)) return false;
      await env.DEDUPE.put(key, "1", { expirationTtl: DEDUPE_TTL_SECONDS });
      return true;
    },
    now: () => new Date(),
  };
}

function status(code: number): Response {
  return new Response(null, { status: code });
}
