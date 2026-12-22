package com.wasel.app.data

import android.content.Context
import com.wasel.app.model.CallLogDto
import com.wasel.app.model.ConversationDto
import com.wasel.app.model.MessageDto
import com.wasel.app.model.RegisterBody
import com.wasel.app.model.TestPushBody
import com.wasel.app.model.TurnCredsDto
import com.wasel.app.model.UserDto
import com.wasel.app.network.ApiClient
import com.wasel.app.network.SignalingClient
import com.wasel.app.webrtc.CallManager
import com.google.firebase.messaging.FirebaseMessaging
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.util.UUID

/**
 * Single in-memory data layer: REST via Retrofit, signaling via WebSocket,
 * FCM token handling and notification events. All state exposed as Flow.
 */
object Repository {
    private lateinit var appContext: Context
    private lateinit var prefs: UserPrefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var api: com.wasel.app.network.WaselApi? = null
    private val signaling = SignalingClient(OkHttpClient.Builder().build())

    val profile = MutableStateFlow<UserDto?>(null)
    val conversations = MutableStateFlow<List<ConversationDto>>(emptyList())
    val messages = MutableStateFlow<Map<String, List<MessageDto>>>(emptyMap())
    val calls = MutableStateFlow<List<CallLogDto>>(emptyList())
    val activeCall = MutableStateFlow<CallLogDto?>(null)
    val wsConnected = MutableStateFlow(false)
    val fcmToken = MutableStateFlow("")
    val userIdState = MutableStateFlow("")
    val serverUrlState = MutableStateFlow(UserPrefs.DEFAULT_SERVER)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow("")
    val testResult = MutableStateFlow("")
    val roomPeers = MutableStateFlow<Set<String>>(emptySet())

    private val _incomingCalls = MutableSharedFlow<JSONObject>(extraBufferCapacity = 8)
    val incomingCalls = _incomingCalls.asSharedFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = UserPrefs(appContext)
        scope.launch {
            prefs.serverUrlFlow.collect { url ->
                serverUrlState.value = url
                api = ApiClient.create(url)
                refreshAll()
            }
        }
        scope.launch { prefs.fcmTokenFlow.collect { fcmToken.value = it } }
        scope.launch {
            prefs.userIdFlow.collect { uid ->
                userIdState.value = uid
                if (uid.isBlank()) activeCall.value = null
            }
        }
        scope.launch { signaling.connected.collect { wsConnected.value = it } }
        scope.launch {
            prefs.profileJsonFlow.collect { json ->
                if (json.isNotBlank()) profile.value = parseProfile(json)
            }
        }
        scope.launch { collectEvents() }
        scope.launch { wsLoop() }
        refreshFcmToken()
    }

    private fun parseProfile(json: String): UserDto? = runCatching {
        val o = JSONObject(json)
        UserDto(
            id = o.getString("id"),
            display_name = o.optString("display_name"),
            handle = o.optString("handle"),
            bio = o.optString("bio"),
            fcm_token = o.optString("fcm_token").ifBlank { null }
        )
    }.getOrNull()

    private fun collectEvents() = scope.launch {
        signaling.events.collect { ev ->
            when (ev.optString("type")) {
                "chat" -> {
                    val payload = ev.optJSONObject("payload") ?: return@collect
                    val convId = payload.optString("conversationId")
                    if (convId.isNotBlank()) {
                        appendMessage(
                            convId,
                            MessageDto(
                                id = UUID.randomUUID().toString(),
                                conversation_id = convId,
                                sender_id = payload.optString("senderId", ev.optString("from")),
                                body = payload.optString("body"),
                                created_at = null
                            )
                        )
                    }
                }
                "call_invite" -> _incomingCalls.tryEmit(ev)
                "offer" -> handleOffer(ev)
                "answer" -> handleAnswer(ev)
                "ice" -> handleIce(ev)
                "peer_joined" -> roomPeers.value = roomPeers.value + ev.optString("peerId")
                "peer_left" -> roomPeers.value = roomPeers.value - ev.optString("peerId")
            }
        }
    }

    private fun wsLoop() = scope.launch {
        prefs.userIdFlow.collect { userId ->
            if (userId.isBlank()) {
                signaling.close()
                return@collect
            }
            while (true) {
                val url = prefs.toWsUrl(serverUrlState.value)
                signaling.connect(url, userId)
                signaling.connected.filter { it }.first()
                signaling.connected.filter { !it }.first()
                delay(3000)
            }
        }
    }

    // ---------- Profile / registration ----------

    fun register(displayName: String, handle: String, bio: String, serverUrl: String, onDone: (Boolean) -> Unit) = scope.launch {
        busy.value = true
        error.value = ""
        try {
            api = ApiClient.create(serverUrl.trim())
            val body = RegisterBody(displayName, handle, bio, fcmToken.value.ifBlank { null })
            val me = api?.registerUser(body) ?: throw IllegalStateException("لا يمكن الوصول إلى الخادم")
            val json = JSONObject()
                .put("id", me.id)
                .put("display_name", me.display_name)
                .put("handle", me.handle)
                .put("bio", me.bio)
                .put("fcm_token", me.fcm_token ?: "")
            prefs.saveProfile(me.id, me.display_name, me.handle, bio, serverUrl.trim(), json.toString())
            profile.value = me
            userIdState.value = me.id
            if (fcmToken.value.isNotBlank()) {
                runCatching { api?.updateFcmToken(me.id, mapOf("fcmToken" to fcmToken.value)) }
            }
            refreshAll()
            onDone(true)
        } catch (t: Throwable) {
            error.value = t.message ?: "فشل التسجيل"
            onDone(false)
        } finally {
            busy.value = false
        }
    }

    fun saveServerUrl(url: String) = scope.launch {
        prefs.saveServerUrl(url.trim())
        api = ApiClient.create(url.trim())
        refreshAll()
    }

    fun logout() = scope.launch {
        signaling.close()
        prefs.clear()
        profile.value = null
        conversations.value = emptyList()
        calls.value = emptyList()
        messages.value = emptyMap()
    }

    // ---------- Conversations & messages ----------

    private fun refreshAll() = scope.launch {
        val uid = userIdState.value.ifBlank { return@launch }
        refreshConversations(uid)
        refreshCalls(uid)
    }

    fun refreshConversations(uid: String = userIdState.value) = scope.launch {
        runCatching { api?.getConversations(uid) }.onSuccess { conversations.value = it.orEmpty() }
    }

    fun openConversation(convId: String) = scope.launch {
        runCatching { api?.getMessages(convId) }.onSuccess { list ->
            val current = messages.value.toMutableMap()
            current[convId] = list.orEmpty()
            messages.value = current
        }
    }

    fun searchUsers(q: String, onResult: (List<UserDto>) -> Unit) = scope.launch {
        onResult(runCatching { api?.searchUsers(q) }.getOrNull().orEmpty())
    }

    fun createConversation(title: String, memberIds: List<String>, onDone: (String?) -> Unit) = scope.launch {
        val created = runCatching {
            api?.createConversation(mapOf("title" to title, "memberIds" to memberIds, "isGroup" to false))
        }.getOrNull()
        if (created != null) refreshConversations()
        onDone(created?.id)
    }

    fun sendMessage(convId: String, text: String, recipientId: String?) = scope.launch {
        val me = profile.value ?: return@launch
        val body = mutableMapOf<String, Any>(
            "senderId" to me.id,
            "senderName" to me.display_name,
            "body" to text,
            "msgType" to "text"
        )
        recipientId?.let { body["recipientId"] = it }
        runCatching { api?.postMessage(convId, body) }
        signaling.send(
            JSONObject()
                .put("type", "chat")
                .put("to", recipientId)
                .put(
                    "payload",
                    JSONObject()
                        .put("conversationId", convId)
                        .put("body", text)
                        .put("senderName", me.display_name)
                        .put("senderId", me.id)
                )
        )
        appendMessage(convId, MessageDto(UUID.randomUUID().toString(), convId, me.id, body = text))
    }

    private fun appendMessage(convId: String, msg: MessageDto) {
        val current = messages.value.toMutableMap()
        current[convId] = (current[convId].orEmpty()) + msg
        messages.value = current
    }

    // ---------- Calls ----------

    fun refreshCalls(uid: String = userIdState.value) = scope.launch {
        runCatching { api?.getCalls(uid) }.onSuccess { calls.value = it.orEmpty() }
    }

    fun startCall(calleeId: String, mode: String, onCreated: (CallLogDto?) -> Unit) = scope.launch {
        val me = profile.value ?: run { onCreated(null); return@launch }
        val log = runCatching {
            api?.createCall(mapOf("callerId" to me.id, "calleeId" to calleeId, "mode" to mode, "status" to "ringing"))
        }.getOrNull()
        activeCall.value = log
        signaling.send(
            JSONObject()
                .put("type", "call_invite")
                .put("to", calleeId)
                .put(
                    "payload",
                    JSONObject()
                        .put("callId", log?.id ?: "")
                        .put("mode", mode)
                        .put("callerName", me.display_name)
                )
        )
        ensureCallEngine(calleeId, mode)
        CallManager.createOffer { sdp -> sendSdp("offer", calleeId, sdp) }
        refreshCalls()
        onCreated(log)
    }

    fun endCall(status: String = "ended") = scope.launch {
        val log = activeCall.value ?: run { CallManager.hangup(); return@launch }
        CallManager.hangup()
        runCatching { api?.updateCall(log.id, mapOf("status" to status, "durationSeconds" to 0)) }
        signaling.send(
            JSONObject()
                .put("type", "call_end")
                .put("to", log.callee_id ?: log.caller_id)
                .put("payload", JSONObject().put("callId", log.id))
        )
        activeCall.value = null
        refreshCalls()
    }

    fun answerCall(callId: String, callerId: String, mode: String) = scope.launch {
        ensureCallEngine(callerId, mode)
        CallManager.markIncoming()
        runCatching { api?.updateCall(callId, mapOf("status" to "answered")) }
    }

    private fun ensureCallEngine(peer: String, mode: String) {
        scope.launch {
            CallManager.ensure(appContext)
            if (CallManager.isRunning) return@launch
            val me = profile.value ?: return@launch
            val creds: TurnCredsDto? = runCatching { api?.getTurnCredentials(me.id) }.getOrNull()
            CallManager.start(
                turnUrls = creds?.urls.orEmpty(),
                username = creds?.username,
                credential = creds?.credential,
                peer = peer,
                onLocalIce = { ice -> sendIce(peer, ice) },
                onRemoteTrack = { /* مسار الصوت/الفيديو يُعرض افتراضياً في المتلقي */ }
            )
        }
    }

    private fun sendSdp(type: String, to: String, sdp: SessionDescription) {
        signaling.send(
            JSONObject()
                .put("type", type)
                .put("to", to)
                .put(
                    "payload",
                    JSONObject()
                        .put("callId", activeCall.value?.id ?: "")
                        .put("sdpType", sdp.type.name.lowercase())
                        .put("sdp", sdp.description)
                )
        )
    }

    private fun sendIce(to: String, ice: IceCandidate) {
        signaling.send(
            JSONObject()
                .put("type", "ice")
                .put("to", to)
                .put(
                    "payload",
                    JSONObject()
                        .put("callId", activeCall.value?.id ?: "")
                        .put(
                            "candidate",
                            JSONObject()
                                .put("sdpMid", ice.sdpMid)
                                .put("sdpMLineIndex", ice.sdpMLineIndex)
                                .put("candidate", ice.sdp)
                        )
                )
        )
    }

    private fun handleOffer(ev: JSONObject) {
        val from = ev.optString("from").ifBlank { CallManager.peerId }
        val p = ev.optJSONObject("payload") ?: return
        ensureCallEngine(from, p.optString("mode", "voice"))
        CallManager.markIncoming()
        val sdp = SessionDescription(SessionDescription.Type.OFFER, p.optString("sdp"))
        CallManager.setRemote(sdp) { ok ->
            if (ok) CallManager.createAnswer { answer -> sendSdp("answer", from, answer) }
        }
    }

    private fun handleAnswer(ev: JSONObject) {
        val p = ev.optJSONObject("payload") ?: return
        val sdp = SessionDescription(SessionDescription.Type.ANSWER, p.optString("sdp"))
        CallManager.setRemote(sdp) { /* جاهز لاستقبال الوسائط */ }
    }

    private fun handleIce(ev: JSONObject) {
        val c = ev.optJSONObject("payload")?.optJSONObject("candidate") ?: return
        val candidate = IceCandidate(
            c.optString("sdpMid"),
            c.optInt("sdpMLineIndex", 0),
            c.optString("candidate")
        )
        CallManager.addIce(candidate)
    }

    fun rejectCall(callId: String, callerId: String) = scope.launch {
        signaling.send(
            JSONObject()
                .put("type", "call_end")
                .put("to", callerId)
                .put("payload", JSONObject().put("callId", callId))
        )
    }

    // ---------- Group room signaling ----------

    fun joinRoom(roomId: String) {
        roomPeers.value = setOf(userIdState.value)
        signaling.send(JSONObject().put("type", "join_room").put("roomId", roomId))
    }

    fun leaveRoom(roomId: String) {
        signaling.send(JSONObject().put("type", "leave_room").put("roomId", roomId))
        roomPeers.value = emptySet()
    }

    // ---------- FCM ----------

    fun refreshFcmToken() {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) onFcmToken(appContext, task.result)
        }
    }

    fun onFcmToken(context: Context, token: String) {
        if (!::prefs.isInitialized) {
            appContext = context.applicationContext
            prefs = UserPrefs(appContext)
        }
        scope.launch {
            prefs.saveFcmToken(token)
            fcmToken.value = token
            val uid = userIdState.value
            if (uid.isNotBlank()) runCatching { api?.updateFcmToken(uid, mapOf("fcmToken" to token)) }
        }
    }

    fun onIncomingCallData(data: Map<String, String>) = scope.launch {
        _incomingCalls.tryEmit(JSONObject(data))
    }

    fun testPush() = scope.launch {
        val token = fcmToken.value
        if (token.isBlank()) {
            testResult.value = "لا يوجد معرّف FCM بعد — اتصل بالإنترنت وأعد فتح التطبيق ثم حاول مجدداً"
            return@launch
        }
        testResult.value = "جارٍ إرسال الإشعار التجريبي…"
        val result = runCatching { api?.testPush(TestPushBody(token, "اختبار واصل", "الإشعارات تعمل ✓")) }.getOrNull()
        testResult.value = when {
            result == null -> "تعذّر الاتصال بالخادم"
            result.ok -> "تم إرسال الإشعار التجريبي بنجاح ✓"
            else -> result.error ?: "رفض الخادم (تحقق من إعداد Firebase Admin في الخلفية)"
        }
    }
}
