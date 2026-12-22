import admin from "firebase-admin";
import fs from "fs";

let ready = false;

export function fcmReady(): boolean {
  return ready;
}

/**
 * Initializes the Firebase Admin SDK (idempotent).
 * Credential resolution order:
 *   1. FIREBASE_SERVICE_ACCOUNT_PATH  -> path to service-account JSON
 *   2. FIREBASE_CREDENTIALS_JSON      -> raw JSON string (container secrets)
 *   3. ./firebase-service-account.json (default local file)
 * If none exists, push notifications are disabled and the server keeps running.
 */
export function initFirebaseAdmin(): void {
  if (admin.apps.length > 0) {
    ready = true;
    return;
  }
  let serviceAccount: admin.ServiceAccount | null = null;

  const path = process.env.FIREBASE_SERVICE_ACCOUNT_PATH || "./firebase-service-account.json";
  if (process.env.FIREBASE_CREDENTIALS_JSON) {
    try {
      serviceAccount = JSON.parse(process.env.FIREBASE_CREDENTIALS_JSON);
    } catch (e) {
      console.warn("[FCM] FIREBASE_CREDENTIALS_JSON is not valid JSON:", (e as Error).message);
    }
  } else if (fs.existsSync(path)) {
    try {
      serviceAccount = JSON.parse(fs.readFileSync(path, "utf8"));
    } catch (e) {
      console.warn("[FCM] Cannot parse service account file:", (e as Error).message);
    }
  }

  if (!serviceAccount || !(serviceAccount.projectId || (serviceAccount as any).project_id)) {
    console.warn("[FCM] No Firebase service account configured; push notifications disabled.");
    console.warn("[FCM] See FIREBASE_SETUP.md to download firebase-service-account.json from the Firebase console.");
    return;
  }

  admin.initializeApp({ credential: admin.credential.cert(serviceAccount) });
  ready = true;
  console.log(`[FCM] Firebase Admin initialized for project ${serviceAccount.projectId || (serviceAccount as any).project_id}`);
}

/** High-priority incoming-call push. Data payload wakes the app; notification payload shows heads-up UI when backgrounded. */
export async function sendIncomingCallPush(
  fcmToken: string,
  payload: { callId: string; callerId: string; callerName: string; mode: "voice" | "video" }
): Promise<void> {
  if (!ready || !fcmToken) return;
  await admin.messaging().send({
    token: fcmToken,
    data: {
      type: "incoming_call",
      callId: payload.callId,
      callerId: payload.callerId,
      callerName: payload.callerName,
      mode: payload.mode,
    },
    notification: {
      title: "مكالمة واردة",
      body: `${payload.callerName} يتصل بك الآن (${payload.mode === "video" ? "فيديو" : "صوت"})`,
    },
    android: {
      priority: "high",
      notification: {
        channelId: "wasel_calls",
        clickAction: "com.wasel.app.action.OPEN_CALL",
        defaultSound: true,
        defaultVibrateTimings: true,
      },
    },
  });
}

/** Chat message push (notification + data so the app can badge the conversation). */
export async function sendMessagePush(
  fcmToken: string,
  title: string,
  body: string,
  conversationId?: string
): Promise<void> {
  if (!ready || !fcmToken) return;
  await admin.messaging().send({
    token: fcmToken,
    data: { type: "message", conversationId: conversationId || "" },
    notification: { title, body },
    android: {
      priority: "high",
      notification: { channelId: "wasel_messages", clickAction: "com.wasel.app.action.OPEN_CHAT" },
    },
  });
}

/** One-off test push (used by scripts/test-fcm.ts). */
export async function sendTestPush(fcmToken: string, title: string, body: string): Promise<string> {
  if (!ready) throw new Error("FCM not initialized: configure firebase-service-account.json first (see FIREBASE_SETUP.md)");
  return admin.messaging().send({
    token: fcmToken,
    data: { type: "test" },
    notification: { title, body },
    android: { priority: "high", notification: { channelId: "wasel_messages" } },
  });
}
