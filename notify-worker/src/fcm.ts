export type SendResult = "sent" | "invalid-token" | "failed";

/** Sends a high-priority data message to one device via the FCM HTTP v1 API. */
export async function sendData(
  projectId: string,
  accessToken: string,
  deviceToken: string,
  data: Record<string, string>,
): Promise<SendResult> {
  const response = await fetch(`https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`, {
    method: "POST",
    headers: { authorization: `Bearer ${accessToken}`, "content-type": "application/json" },
    body: JSON.stringify({ message: { token: deviceToken, android: { priority: "high" }, data } }),
  });
  if (response.ok) return "sent";
  // 404 UNREGISTERED: the app was uninstalled or the token was replaced.
  return response.status === 404 ? "invalid-token" : "failed";
}
