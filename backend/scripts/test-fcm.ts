/**
 * Sends a test FCM push to a single device token.
 * Usage:
 *   npm run test:fcm <FCM_REGISTRATION_TOKEN>
 *   FCM_TEST_TOKEN=... npm run test:fcm
 * The token is printed in the app: Settings screen -> "معرّف الإشعارات".
 */
import "dotenv/config";
import { initFirebaseAdmin, fcmReady, sendTestPush } from "../services/fcm";

async function main(): Promise<void> {
  initFirebaseAdmin();
  if (!fcmReady()) {
    console.error("✗ FCM is not initialized. Put firebase-service-account.json next to package.json (see FIREBASE_SETUP.md).");
    process.exit(1);
  }
  const token = process.argv[2] || process.env.FCM_TEST_TOKEN;
  if (!token) {
    console.error("Usage: npm run test:fcm <fcm-token>");
    process.exit(1);
  }
  const messageId = await sendTestPush(token, "اختبار واصل", "هذه رسالة تجريبية من خادم واصل — الإشعارات تعمل ✓");
  console.log("✓ Push sent:", messageId);
}

main().catch((e) => {
  console.error("Push failed:", e);
  process.exit(1);
});
