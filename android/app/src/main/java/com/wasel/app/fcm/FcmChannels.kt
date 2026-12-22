package com.wasel.app.fcm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.wasel.app.R

/** Notification channels shared by FCM service and local notifications. */
object FcmChannels {
    const val CALLS = "wasel_calls"
    const val MESSAGES = "wasel_messages"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CALLS, context.getString(R.string.channel_calls_name), NotificationManager.IMPORTANCE_HIGH).apply {
                description = context.getString(R.string.channel_calls_desc)
                enableVibration(true)
                enableLights(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(MESSAGES, context.getString(R.string.channel_messages_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_messages_desc)
            }
        )
    }
}
