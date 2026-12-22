package com.wasel.app.network

import com.wasel.app.model.CallLogDto
import com.wasel.app.model.ConversationDto
import com.wasel.app.model.MessageDto
import com.wasel.app.model.RegisterBody
import com.wasel.app.model.TestPushBody
import com.wasel.app.model.TestPushResult
import com.wasel.app.model.TurnCredsDto
import com.wasel.app.model.UserDto
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface WaselApi {
    @POST("api/users")
    suspend fun registerUser(@Body body: RegisterBody): UserDto

    @POST("api/users/{userId}/fcm-token")
    suspend fun updateFcmToken(@Path("userId") userId: String, @Body body: Map<String, String>): Map<String, Any>

    @GET("api/users")
    suspend fun searchUsers(@Query("q") q: String): List<UserDto>

    @GET("api/conversations")
    suspend fun getConversations(@Query("userId") userId: String): List<ConversationDto>

    @POST("api/conversations")
    suspend fun createConversation(@Body body: Map<String, Any>): ConversationDto

    @GET("api/conversations/{id}/messages")
    suspend fun getMessages(@Path("id") id: String): List<MessageDto>

    @POST("api/conversations/{id}/messages")
    suspend fun postMessage(@Path("id") id: String, @Body body: Map<String, Any>): MessageDto

    @GET("api/calls/{userId}")
    suspend fun getCalls(@Path("userId") userId: String): List<CallLogDto>

    @POST("api/calls")
    suspend fun createCall(@Body body: Map<String, Any>): CallLogDto

    @PATCH("api/calls/{id}")
    suspend fun updateCall(@Path("id") id: String, @Body body: Map<String, Any>): Map<String, Any>

    @GET("api/turn-credentials/{userId}")
    suspend fun getTurnCredentials(@Path("userId") userId: String): TurnCredsDto

    @POST("api/test-push")
    suspend fun testPush(@Body body: TestPushBody): TestPushResult
}

object ApiClient {
    private val http = OkHttpClient.Builder().build()

    fun create(baseUrl: String): WaselApi {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(http)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(WaselApi::class.java)
    }
}
