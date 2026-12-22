package com.wasel.app.fcm

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.wasel.app.MainActivity
import com.wasel.app.R
import com.wasel.app.call.IncomingCallActivity
import com.wasel.app.data.Repository

/**
 * Receives FCM pushes:
 *  - data type=incoming_call -> high-priority full-screen call notification (heads-up + lock screen)
 *  - message notifications  -> standard message channel notification, tap opens the chat
 * Also persists the refreshed FCM registration token and uploads it to the backend.
 */
class WaselMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Repository.onFcmToken(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        FcmChannels.ensure(this)
        val data = message.data
        val type = data["type"] ?: "message"

        when (type) {
            "incoming_call" -> showIncomingCall(data)
            else -> showMessage(message, data)
        }
    }

    private fun showIncomingCall(data: Map<String, String>) {
        val callId = data["callId"].orEmpty()
        val callerId = data["callerId"].orEmpty()
        val callerName = data["callerName"] ?: "متصل"
        val mode = data["mode"] ?: "voice"

        val fullScreenIntent = Intent(this, IncomingCallActivity::class.java).apply {
            putExtra("callId", callId)
            putExtra("callerId", callerId)
            putExtra("callerName", callerName)
            putExtra("mode", mode)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this, 101, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentPi = PendingIntent.getActivity(
            this, 102,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, FcmChannels.CALLS)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("مكالمة واردة")
            .setContentText("$callerName يتصل الآن (${if (mode == "video") "فيديو" else "صوت"})")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(contentPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(callId.hashCode(), notif)
        }
        Repository.onIncomingCallData(data)
    }

    private fun showMessage(message: RemoteMessage, data: Map<String, String>) {
        val title = message.notification?.title ?: data["title"] ?: "واصل"
        val body = message.notification?.body ?: data["body"] ?: "رسالة جديدة"

        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra("conversationId", data["conversationId"])
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPi = PendingIntent.getActivity(
            this, 202, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, FcmChannels.MESSAGES)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(System.currentTimeMillis().toInt(), notif)
        }
    }
}
