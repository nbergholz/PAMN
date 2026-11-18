import { importPKCS8, SignJWT } from "jose";

const TOKEN_URL = "https://oauth2.googleapis.com/token";
const SCOPES = [
  "https://www.googleapis.com/auth/datastore",
  "https://www.googleapis.com/auth/firebase.messaging",
].join(" ");

interface ServiceAccount {
  client_email: string;
  private_key: string;
}

/** Cached per isolate, so the key is only signed again shortly before the token expires. */
let cached: { token: string; expiresAt: number } | undefined;

/** OAuth access token of the service account for Firestore and FCM. */
export async function accessToken(serviceAccountJson: string): Promise<string> {
  if (cached && cached.expiresAt > Date.now() + 60_000) return cached.token;

  const account: ServiceAccount = JSON.parse(serviceAccountJson);
  const assertion = await new SignJWT({ scope: SCOPES })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(account.client_email)
    .setAudience(TOKEN_URL)
    .setIssuedAt()
    .setExpirationTime("1h")
    .sign(await importPKCS8(account.private_key, "RS256"));

  const response = await fetch(TOKEN_URL, {
    method: "POST",
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  if (!response.ok) throw new Error(`OAuth token request failed: ${response.status}`);

  const { access_token, expires_in } = await response.json<{ access_token: string; expires_in: number }>();
  cached = { token: access_token, expiresAt: Date.now() + expires_in * 1000 };
  return access_token;
}
