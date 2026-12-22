package com.wasel.app.telecom

import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccountHandle

/**
 * System Telecom integration: surfaces Wasel calls in the native dialer UI
 * (incoming/outgoing connection hooks). Media itself flows over WebRTC.
 */
class WaselConnectionService : ConnectionService() {

    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection = buildConnection().apply { setRinging() }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest?
    ): Connection = buildConnection().apply { setDialing() }

    private fun buildConnection(): Connection = object : Connection() {
        override fun onAnswer() = setActive()
        override fun onDisconnect() {
            setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
            destroy()
        }
        override fun onReject() {
            setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
            destroy()
        }
        override fun onHold() = setOnHold()
        override fun onUnhold() = setActive()
    }
}
