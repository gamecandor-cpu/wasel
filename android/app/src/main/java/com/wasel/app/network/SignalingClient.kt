package com.wasel.app.network

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * WebSocket signaling transport: register presence, relay offer/answer/ICE,
 * call invites, room membership and in-app chat. Reconnection is driven by
 * the Repository loop.
 */
class SignalingClient(private val httpClient: OkHttpClient) {
    private var socket: WebSocket? = null
    private var currentUrl: String? = null
    private var currentUserId: String? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 64)
    val events: SharedFlow<JSONObject> = _events.asSharedFlow()

    fun connect(url: String, userId: String) {
        if (socket != null && _connected.value) return
        currentUrl = url
        currentUserId = userId
        open()
    }

    private fun open() {
        val url = currentUrl ?: return
        val request = Request.Builder().url(url).build()
        socket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
                sendRegister()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching { _events.tryEmit(JSONObject(text)) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
            }
        })
    }

    fun send(payload: JSONObject) {
        socket?.send(payload.toString())
    }

    fun sendRegister() {
        currentUserId?.let {
            send(JSONObject().put("type", "register").put("userId", it))
        }
    }

    fun close() {
        socket?.close(1000, "bye")
        socket = null
        _connected.value = false
    }
}
