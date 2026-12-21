package com.kynectia.tv.data

import android.content.Context
import com.kynectia.tv.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

interface TvApiService {

    @POST("tv/session")
    suspend fun createSession(): ApiResponse<TvSessionData>

    @GET("tv/session/{sessionId}")
    suspend fun getSessionStatus(
        @Path("sessionId") sessionId: String,
        @Query("source") source: String = "tv"
    ): ApiResponse<TvSessionStatus>

    @POST("tv/disconnect/{sessionId}")
    suspend fun disconnect(@Path("sessionId") sessionId: String): ApiResponse<Unit>

    @POST("tv/reset-workout/{sessionId}")
    suspend fun resetWorkout(@Path("sessionId") sessionId: String): ApiResponse<Unit>

    @POST("tv/command")
    suspend fun sendRemoteCommand(@Body body: TvCommandRequest): ApiResponse<TvCommandResponse>

    @POST("tv/state")
    suspend fun updateTvState(@Body body: TvStatePushRequest): ApiResponse<JsonElement?>

    @POST("tv/media-state/{sessionId}")
    suspend fun publishMediaState(
        @Path("sessionId") sessionId: String,
        @Body body: TvMediaNowPlayingPayload
    ): ApiResponse<TvMediaNowPlayingPayload>

    @GET("spotify/now-playing")
    suspend fun getSpotifyNowPlaying(
        @Query("userId") userId: Int = 1
    ): ApiResponse<SpotifyNowPlayingData>

    @POST("spotify/control")
    suspend fun controlSpotifyPlayback(
        @Body body: SpotifyControlRequest
    ): ApiResponse<SpotifyControlResponse>

    @GET("spotify/devices")
    suspend fun getSpotifyDevices(
        @Query("userId") userId: Int = 1
    ): ApiResponse<SpotifyDevicesResponse>

    @POST("spotify/transfer")
    suspend fun transferSpotifyPlayback(
        @Body body: SpotifyTransferRequest
    ): ApiResponse<SpotifyTransferResponse>

    @POST("sync/user-theme")
    suspend fun updateUserTheme(
        @Body body: TvUpdateUserThemeRequest
    ): ApiResponse<TvUpdateUserThemeResponse>

    @GET("workouts")
    suspend fun getWorkouts(
        @Query("search") search: String? = null,
        @Query("difficulty_level") difficultyLevel: String? = null,
        @Query("category") category: String? = null,
        @Query("limit") limit: Int = 100
    ): ApiResponse<List<WorkoutRoutine>>

    @GET("workouts/{id}")
    suspend fun getWorkoutById(@Path("id") id: Int): ApiResponse<WorkoutRoutine>

    @GET("exercises")
    suspend fun getExercises(
        @Query("limit") limit: Int = 200
    ): ApiResponse<List<Exercise>>

    @POST("exercises/{id}/thumbnail")
    suspend fun saveExerciseThumbnail(
        @Path("id") id: Int,
        @Body body: TvSaveExerciseThumbnailRequest
    ): ApiResponse<TvSaveExerciseThumbnailResponse>

    @POST("workouts/sessions/finish")
    suspend fun finishWorkoutSession(@Body body: TvFinishWorkoutSessionRequest): ApiResponse<Unit>

    @GET("workouts/user/last-performance")
    suspend fun getLastExerciseLogs(@Query("userId") userId: Int? = null): ApiResponse<List<TvLastExercisePerformance>>

    @GET("workouts/user/history")
    suspend fun getWorkoutHistory(
        @Query("userId") userId: Int? = null,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 200
    ): ApiResponse<List<TvWorkoutHistoryItem>>

    @DELETE("workouts/sessions/{id}")
    suspend fun deleteWorkoutSession(
        @Path("id") id: Int,
        @Query("userId") userId: Int? = null
    ): ApiResponse<JsonElement?>
}

object TvApiClient {
    private var service: TvApiService? = null
    var baseUrl: String = BuildConfig.DEFAULT_BASE_URL
        set(value) {
            field = if (value.endsWith("/")) value else "$value/"
            service = null
        }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun getService(): TvApiService {
        return service ?: synchronized(this) {
            service ?: createService().also { service = it }
        }
    }

    private fun createService(): TvApiService {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(3000, TimeUnit.MILLISECONDS)
            .readTimeout(3000, TimeUnit.MILLISECONDS)
            .writeTimeout(3000, TimeUnit.MILLISECONDS)
            .addInterceptor(loggingInterceptor)
            .build()

        val contentType = "application/json".toMediaType()

        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(TvApiService::class.java)
    }

    fun resolveRemoteMediaUrl(urlOrPath: String?): String? {
        if (urlOrPath.isNullOrBlank()) return null
        if (urlOrPath.startsWith("file://")) return urlOrPath
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            if (urlOrPath.contains("://localhost") || urlOrPath.contains("://127.0.0.1") || urlOrPath.contains("://10.0.2.2") || urlOrPath.contains("://192.168.0.24")) {
                return urlOrPath
                    .replace("://localhost", "://192.168.20.8")
                    .replace("://127.0.0.1", "://192.168.20.8")
                    .replace("://10.0.2.2", "://192.168.20.8")
                    .replace("://192.168.0.24", "://192.168.20.8")
            }
            return urlOrPath
        }
        val root = try {
            val uri = java.net.URI(baseUrl)
            if (uri.port != -1) {
                "${uri.scheme}://${uri.host}:${uri.port}"
            } else {
                "${uri.scheme}://${uri.host}"
            }
        } catch (_: Exception) {
            baseUrl.substringBefore("/api/v1").removeSuffix("/")
        }
        val cleanPath = if (urlOrPath.startsWith("/")) urlOrPath else "/$urlOrPath"
        return "$root$cleanPath"
    }

    /**
     * Resuelve la URL de video o imagen priorizando siempre el archivo guardado localmente
     * en la TV (`file://...`) para reproducir al instante incluso sin red ni servidor.
     */
    fun resolveMediaUrl(urlOrPath: String?): String? {
        if (urlOrPath.isNullOrBlank()) return null
        val localUri = TvLocalMediaCache.getLocalUri(urlOrPath)
        if (!localUri.isNullOrBlank()) {
            return localUri
        }
        if (TvTrainingRepository.isLocalOnlyMode.value) {
            return null
        }
        return resolveRemoteMediaUrl(urlOrPath)
    }
}
