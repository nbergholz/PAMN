import { createRemoteJWKSet, jwtVerify } from "jose";

/** Public keys that sign Firebase ID tokens; jose caches them per isolate. */
const FIREBASE_KEYS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

/** Returns the uid of a valid Firebase ID token of the project, or null. */
export async function verifyIdToken(idToken: string, projectId: string): Promise<string | null> {
  try {
    const { payload } = await jwtVerify(idToken, FIREBASE_KEYS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
    });
    return payload.sub ?? null;
  } catch {
    return null;
  }
}
