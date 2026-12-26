package com.kynectia.tv.data

import android.content.Context
import android.content.SharedPreferences
import com.kynectia.tv.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    @GET("sync/status")
    suspend fun getSyncStatus(
        @Query("userId") userId: Int? = null,
        @Query("sessionId") sessionId: String? = null
    ): ApiResponse<TvSyncStatusData>

    @GET("workouts/user/my-routines")
    suspend fun getMyRoutines(
        @Query("userId") userId: Int? = null
    ): ApiResponse<TvMyRoutinesResponse>

    @POST("workouts/user/my-routines")
    suspend fun addMyRoutine(
        @Body body: TvAddMyRoutineRequest
    ): ApiResponse<TvMyRoutinesResponse>

    @DELETE("workouts/user/my-routines/{routineId}")
    suspend fun removeMyRoutine(
        @Path("routineId") routineId: Int,
        @Query("userId") userId: Int? = null
    ): ApiResponse<TvMyRoutinesResponse>

    @PUT("workouts/user/my-routines/reorder")
    suspend fun reorderMyRoutines(
        @Body body: TvReorderMyRoutinesRequest
    ): ApiResponse<TvMyRoutinesResponse>

    @PUT("workouts/user/my-routines/{routineId}/exercises")
    suspend fun updateMyRoutineExercises(
        @Path("routineId") routineId: Int,
        @Body body: TvUpdateMyRoutineExercisesRequest
    ): ApiResponse<TvUpdateMyRoutineExercisesResponse>

    @POST("workouts/user/cyclic-setting")
    suspend fun setCyclicRoutinesSetting(
        @Body body: TvCyclicRoutinesSettingRequest
    ): ApiResponse<TvMyRoutinesResponse>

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

    @GET("muscles")
    suspend fun getMuscles(): ApiResponse<List<MuscleGroup>>

    @GET("equipment")
    suspend fun getEquipment(): ApiResponse<List<EquipmentItem>>

    @POST("exercises/{id}/thumbnail")
    suspend fun saveExerciseThumbnail(
        @Path("id") id: Int,
        @Body body: TvSaveExerciseThumbnailRequest
    ): ApiResponse<TvSaveExerciseThumbnailResponse>

    @GET("workouts/sessions/active")
    suspend fun getActiveWorkoutSession(
        @Query("userId") userId: Int? = null
    ): ApiResponse<TvActiveWorkoutSessionResponse>

    @POST("workouts/sessions/start")
    suspend fun startWorkoutSession(
        @Body body: TvStartWorkoutSessionRequest
    ): ApiResponse<TvActiveWorkoutSessionData>

    @POST("workouts/sessions/cancel")
    suspend fun cancelWorkoutSession(
        @Body body: TvCancelWorkoutSessionRequest = TvCancelWorkoutSessionRequest()
    ): ApiResponse<JsonElement?>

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

    @GET("body-progress")
    suspend fun getBodyProgress(
        @Query("userId") userId: Int,
        @Query("limit") limit: Int = 100
    ): ApiResponse<TvBodyProgressResponse>

    @POST("body-progress")
    suspend fun createBodyMeasurement(
        @Body body: TvCreateBodyMeasurementRequest
    ): ApiResponse<TvBodyMeasurementEntry>

    @DELETE("body-progress/{id}")
    suspend fun deleteBodyMeasurement(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @PUT("body-progress/scale")
    suspend fun savePairedScale(
        @Body body: TvSavePairedBleScaleRequest
    ): ApiResponse<TvPairedBleScaleDto?>

    @GET("ads/active")
    suspend fun getActiveAds(
        @Query("placement") placement: String? = null
    ): ApiResponse<TvActiveAdsResponse>

    @POST("ads/{id}/impression")
    suspend fun recordAdImpression(@Path("id") id: Int): ApiResponse<JsonElement?>

    @POST("ads/{id}/click")
    suspend fun recordAdClick(@Path("id") id: Int): ApiResponse<JsonElement?>

    @GET("reminders")
    suspend fun getReminders(@Query("userId") userId: Int): ApiResponse<TvRemindersResponse>

    @POST("reminders")
    suspend fun createReminder(@Body body: TvSaveReminderRequest): ApiResponse<TvReminderItem>

    @PUT("reminders/{id}")
    suspend fun updateReminder(@Path("id") id: Int, @Body body: TvSaveReminderRequest): ApiResponse<TvReminderItem>

    @PATCH("reminders/{id}/toggle")
    suspend fun toggleReminder(@Path("id") id: Int, @Body body: TvToggleReminderRequest): ApiResponse<TvReminderItem>

    @DELETE("reminders/{id}")
    suspend fun deleteReminder(@Path("id") id: Int, @Query("userId") userId: Int): ApiResponse<JsonElement?>

    @GET("nutrition/goals")
    suspend fun getNutritionGoals(@Query("userId") userId: Int): ApiResponse<TvNutritionGoalDto>

    @PUT("nutrition/goals")
    suspend fun updateNutritionGoals(@Body body: TvUpdateNutritionGoalsRequest): ApiResponse<TvNutritionGoalDto>

    @GET("nutrition/foods")
    suspend fun getNutritionFoods(
        @Query("userId") userId: Int,
        @Query("search") search: String? = null
    ): ApiResponse<List<TvFoodCatalogItem>>

    @GET("nutrition/daily")
    suspend fun getNutritionDaily(
        @Query("userId") userId: Int,
        @Query("date") date: String? = null
    ): ApiResponse<TvNutritionDailyResponse>

    @POST("nutrition/logs")
    suspend fun createNutritionLog(@Body body: TvCreateNutritionLogRequest): ApiResponse<TvNutritionLogItem>

    @DELETE("nutrition/logs/{id}")
    suspend fun deleteNutritionLog(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @POST("nutrition/water")
    suspend fun addNutritionWater(@Body body: TvAddNutritionWaterRequest): ApiResponse<JsonElement?>

    @DELETE("nutrition/water/{id}")
    suspend fun deleteNutritionWater(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @GET("nutrition/stats")
    suspend fun getNutritionStats(
        @Query("userId") userId: Int,
        @Query("range") range: String = "7d"
    ): ApiResponse<TvNutritionStatsResponse>
}

object TvApiClient {
    const val INTERNET_BASE_URL = "https://kynectia.maldo.uk/api/v1/"
    const val LAN_BASE_URL = "http://192.168.20.8:4000/api/v1/"

    private const val NETWORK_PREFS_NAME = "kynectia_tv_network_prefs"
    private const val KEY_USE_INTERNET = "tv_use_internet_connection"

    @Volatile
    private var networkPrefs: SharedPreferences? = null

    private val _isInternetMode = MutableStateFlow(true)
    val isInternetMode: StateFlow<Boolean> = _isInternetMode.asStateFlow()

    private var service: TvApiService? = null
    var baseUrl: String = INTERNET_BASE_URL
        set(value) {
            field = if (value.endsWith("/")) value else "$value/"
            service = null
        }

    fun init(context: Context) {
        if (networkPrefs == null) {
            synchronized(this) {
                if (networkPrefs == null) {
                    val p = context.applicationContext.getSharedPreferences(NETWORK_PREFS_NAME, Context.MODE_PRIVATE)
                    networkPrefs = p
                    val useInternet = p.getBoolean(KEY_USE_INTERNET, true)
                    _isInternetMode.value = useInternet
                    baseUrl = if (useInternet) INTERNET_BASE_URL else LAN_BASE_URL
                }
            }
        }
    }

    fun setInternetMode(context: Context, useInternet: Boolean) {
        init(context)
        networkPrefs?.edit()?.putBoolean(KEY_USE_INTERNET, useInternet)?.apply()
        _isInternetMode.value = useInternet
        baseUrl = if (useInternet) INTERNET_BASE_URL else LAN_BASE_URL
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
            .connectTimeout(8000, TimeUnit.MILLISECONDS)
            .readTimeout(10000, TimeUnit.MILLISECONDS)
            .writeTimeout(10000, TimeUnit.MILLISECONDS)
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

    private fun currentRootOrigin(): String {
        return try {
            val uri = java.net.URI(baseUrl)
            if (uri.port != -1) {
                "${uri.scheme}://${uri.host}:${uri.port}"
            } else {
                "${uri.scheme}://${uri.host}"
            }
        } catch (_: Exception) {
            baseUrl.substringBefore("/api/v1").removeSuffix("/")
        }
    }

    fun resolveRemoteMediaUrl(urlOrPath: String?): String? {
        if (urlOrPath.isNullOrBlank()) return null
        if (urlOrPath.startsWith("file://")) return urlOrPath
        val root = currentRootOrigin()
        if (urlOrPath.startsWith("http://") || urlOrPath.startsWith("https://")) {
            val isKynectiaHost = urlOrPath.contains("://localhost") ||
                urlOrPath.contains("://127.0.0.1") ||
                urlOrPath.contains("://10.0.2.2") ||
                urlOrPath.contains("://192.168.0.24") ||
                urlOrPath.contains("://192.168.20.8") ||
                urlOrPath.contains("://kynectia.maldo.uk")
            if (isKynectiaHost) {
                return try {
                    val uri = java.net.URI(urlOrPath)
                    val path = uri.rawPath ?: ""
                    val query = uri.rawQuery?.let { "?$it" } ?: ""
                    "$root$path$query"
                } catch (_: Exception) {
                    urlOrPath
                }
            }
            return urlOrPath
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
