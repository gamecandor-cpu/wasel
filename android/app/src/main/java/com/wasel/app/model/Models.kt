package com.wasel.app.model

data class UserDto(
    val id: String,
    val display_name: String,
    val handle: String,
    val bio: String = "",
    val fcm_token: String? = null
)

data class RegisterBody(
    val displayName: String,
    val handle: String,
    val bio: String = "",
    val fcmToken: String? = null
)

data class ConversationDto(
    val id: String,
    val title: String? = null,
    val is_group: Boolean = false,
    val created_at: String? = null,
    val last_message: String? = null
)

data class MessageDto(
    val id: String,
    val conversation_id: String,
    val sender_id: String,
    val msg_type: String = "text",
    val body: String,
    val media_url: String? = null,
    val created_at: String? = null
)

data class CallLogDto(
    val id: String,
    val caller_id: String,
    val callee_id: String? = null,
    val room_id: String? = null,
    val mode: String = "voice",
    val status: String = "ringing",
    val duration_seconds: Int = 0,
    val started_at: String? = null,
    val ended_at: String? = null
)

data class TurnCredsDto(
    val urls: List<String>,
    val username: String,
    val credential: String,
    val ttl: Int
)

data class TestPushBody(
    val fcmToken: String,
    val title: String? = null,
    val body: String? = null
)

data class TestPushResult(
    val ok: Boolean = false,
    val messageId: String? = null,
    val error: String? = null
)
