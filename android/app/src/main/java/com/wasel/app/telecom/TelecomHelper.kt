package com.wasel.app.telecom

import android.content.ComponentName
import android.content.Context
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager

/** Registers Wasel as a connection-manager account with the system Telecom service. */
object TelecomHelper {
    private const val ACCOUNT_ID = "wasel-main"

    fun register(context: Context) {
        runCatching {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return@runCatching
            val component = ComponentName(context, WaselConnectionService::class.java)
            val handle = PhoneAccountHandle(component, ACCOUNT_ID)
            if (tm.getPhoneAccount(handle) == null) {
                val account = PhoneAccount.Builder(handle, "واصل")
                    .setCapabilities(PhoneAccount.CAPABILITY_CONNECTION_MANAGER)
                    .build()
                tm.registerPhoneAccount(account)
            }
        }
    }
}
