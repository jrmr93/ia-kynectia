package com.kynectia.app.data.api

import com.kynectia.app.data.model.*
import kotlinx.serialization.json.JsonElement
import retrofit2.http.*

interface KynectiaApiService {

    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): ApiResponse<LoginResponseData>

    @GET("auth/google-config")
    suspend fun getGoogleConfig(): ApiResponse<GoogleConfigData>

    @POST("auth/google")
    suspend fun loginWithGoogle(@Body body: GoogleLoginRequest): ApiResponse<LoginResponseData>

    @PUT("auth/onboarding")
    suspend fun saveOnboarding(@Body body: OnboardingRequest): ApiResponse<UserProfile>

    @POST("auth/mobile-logout")
    suspend fun mobileLogout(): ApiResponse<JsonElement?>

    @GET("auth/me")
    suspend fun getProfile(): ApiResponse<UserProfile>

    @GET("workouts")
    suspend fun getWorkouts(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Query("search") search: String? = null,
        @Query("difficultyLevel") difficultyLevel: String? = null,
        @Query("category") category: String? = null
    ): ApiResponse<List<WorkoutRoutine>>

    @GET("workouts/{id}")
    suspend fun getWorkoutById(@Path("id") id: Int): ApiResponse<WorkoutRoutine>

    @GET("exercises")
    suspend fun getExercises(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 50,
        @Query("search") search: String? = null
    ): ApiResponse<List<Exercise>>

    @GET("exercises/{id}")
    suspend fun getExerciseById(@Path("id") id: Int): ApiResponse<Exercise>

    @POST("exercises/{id}/thumbnail")
    suspend fun saveExerciseThumbnail(
        @Path("id") id: Int,
        @Body body: SaveExerciseThumbnailRequest
    ): ApiResponse<SaveExerciseThumbnailResponse>

    @GET("muscles")
    suspend fun getMuscles(): ApiResponse<List<MuscleGroup>>

    @GET("equipment")
    suspend fun getEquipment(): ApiResponse<List<EquipmentItem>>

    @POST("tv/pair")
    suspend fun pairWithTv(@Body body: TvPairRequest): ApiResponse<TvPairResponse>

    @GET("tv/session/{sessionId}")
    suspend fun getTvSessionStatus(@Path("sessionId") sessionId: String): ApiResponse<TvPairResponse>

    @POST("tv/state")
    suspend fun updateTvState(@Body body: TvLiveWorkoutPayload): ApiResponse<Map<String, Boolean>>

    @POST("tv/disconnect/{sessionId}")
    suspend fun disconnectTv(@Path("sessionId") sessionId: String): ApiResponse<Map<String, Boolean>>

    @POST("tv/reset-workout/{sessionId}")
    suspend fun resetTvWorkout(@Path("sessionId") sessionId: String): ApiResponse<Map<String, Boolean>>

    @POST("tv/commands/consume/{sessionId}")
    suspend fun consumeTvCommands(@Path("sessionId") sessionId: String): ApiResponse<TvConsumeCommandsResponse>

    @POST("tv/rotate/{sessionId}")
    suspend fun rotateTvScreen(
        @Path("sessionId") sessionId: String,
        @Body body: TvRotateRequest = TvRotateRequest()
    ): ApiResponse<TvRotateResponse>

    @POST("tv/theme/{sessionId}")
    suspend fun syncTvTheme(
        @Path("sessionId") sessionId: String,
        @Body body: TvThemeRequest
    ): ApiResponse<TvThemeResponse>

    @POST("tv/media/{sessionId}")
    suspend fun sendTvMediaControl(
        @Path("sessionId") sessionId: String,
        @Body body: TvMediaControlRequest
    ): ApiResponse<TvMediaControlResponse>

    @POST("tv/media-state/{sessionId}")
    suspend fun publishMediaState(
        @Path("sessionId") sessionId: String,
        @Body body: TvMediaNowPlayingPayload
    ): ApiResponse<TvMediaNowPlayingPayload>

    @GET("sync/status")
    suspend fun getSyncStatus(
        @Query("userId") userId: Int? = null,
        @Query("sessionId") sessionId: String? = null
    ): ApiResponse<SyncStatusData>

    @POST("sync/user-theme")
    suspend fun updateUserTheme(
        @Body body: UpdateUserThemeRequest
    ): ApiResponse<UpdateUserThemeResponse>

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

    @GET("workouts/sessions/active")
    suspend fun getActiveWorkoutSession(@Query("userId") userId: Int? = null): ApiResponse<ActiveWorkoutSessionResponse>

    @POST("workouts/sessions/start")
    suspend fun startWorkoutSession(@Body body: StartWorkoutSessionRequest): ApiResponse<ActiveWorkoutSessionData>

    @POST("workouts/sessions/finish")
    suspend fun finishWorkoutSession(@Body body: FinishWorkoutSessionRequest): ApiResponse<ActiveWorkoutSessionData>

    @POST("workouts/sessions/cancel")
    suspend fun cancelWorkoutSession(@Body body: CancelWorkoutSessionRequest = CancelWorkoutSessionRequest()): ApiResponse<JsonElement?>

    @DELETE("workouts/sessions/{id}")
    suspend fun deleteWorkoutSession(
        @Path("id") sessionId: Int,
        @Query("userId") userId: Int? = null
    ): ApiResponse<JsonElement?>

    @GET("workouts/user/last-performance")
    suspend fun getLastExerciseLogs(@Query("userId") userId: Int? = null): ApiResponse<List<LastExercisePerformance>>

    @GET("workouts/user/history")
    suspend fun getWorkoutHistory(
        @Query("userId") userId: Int? = null,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 200
    ): ApiResponse<List<WorkoutHistoryItem>>

    @GET("workouts/user/my-routines")
    suspend fun getMyRoutines(
        @Query("userId") userId: Int? = null
    ): ApiResponse<MyRoutinesResponse>

    @POST("workouts/user/my-routines")
    suspend fun addMyRoutine(
        @Body body: AddMyRoutineRequest
    ): ApiResponse<MyRoutinesResponse>

    @DELETE("workouts/user/my-routines/{routineId}")
    suspend fun removeMyRoutine(
        @Path("routineId") routineId: Int,
        @Query("userId") userId: Int? = null
    ): ApiResponse<MyRoutinesResponse>

    @PUT("workouts/user/my-routines/reorder")
    suspend fun reorderMyRoutines(
        @Body body: ReorderMyRoutinesRequest
    ): ApiResponse<MyRoutinesResponse>

    @PUT("workouts/user/my-routines/{routineId}/exercises")
    suspend fun updateMyRoutineExercises(
        @Path("routineId") routineId: Int,
        @Body body: UpdateMyRoutineExercisesRequest
    ): ApiResponse<UpdateMyRoutineExercisesResponse>

    @POST("workouts/user/cyclic-setting")
    suspend fun setCyclicRoutinesSetting(
        @Body body: CyclicRoutinesSettingRequest
    ): ApiResponse<MyRoutinesResponse>

    @GET("body-progress")
    suspend fun getBodyProgress(
        @Query("userId") userId: Int,
        @Query("limit") limit: Int = 100
    ): ApiResponse<BodyProgressResponse>

    @POST("body-progress")
    suspend fun createBodyMeasurement(
        @Body body: CreateBodyMeasurementRequest
    ): ApiResponse<BodyMeasurementEntry>

    @DELETE("body-progress/{id}")
    suspend fun deleteBodyMeasurement(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @Multipart
    @POST("body-progress/upload-photo")
    suspend fun uploadProgressPhoto(
        @Part photo: okhttp3.MultipartBody.Part
    ): ApiResponse<ProgressPhotoUploadResponse>

    @PUT("body-progress/scale")
    suspend fun savePairedScale(
        @Body body: SavePairedBleScaleRequest
    ): ApiResponse<PairedBleScaleDto?>

    @GET("ads/active")
    suspend fun getActiveAds(
        @Query("placement") placement: String? = null
    ): ApiResponse<ActiveAdsResponse>

    @POST("ads/{id}/impression")
    suspend fun recordAdImpression(@Path("id") id: Int): ApiResponse<JsonElement?>

    @POST("ads/{id}/click")
    suspend fun recordAdClick(@Path("id") id: Int): ApiResponse<JsonElement?>

    @POST("notifications/token")
    suspend fun registerFcmToken(@Body body: RegisterFcmTokenRequest): ApiResponse<JsonElement?>

    @DELETE("notifications/token")
    suspend fun removeFcmToken(@Query("token") token: String? = null): ApiResponse<JsonElement?>

    @GET("notifications/preferences")
    suspend fun getNotificationPreferences(): ApiResponse<NotificationPreferencesDto>

    @PUT("notifications/preferences")
    suspend fun updateNotificationPreferences(@Body body: NotificationPreferencesDto): ApiResponse<NotificationPreferencesDto>

    @GET("notifications/inbox")
    suspend fun getNotificationInbox(@Query("limit") limit: Int = 30): ApiResponse<NotificationInboxResponse>

    @POST("notifications/read")
    suspend fun markNotificationsRead(@Body body: MarkNotificationsReadRequest): ApiResponse<JsonElement?>

    @GET("reminders")
    suspend fun getReminders(@Query("userId") userId: Int): ApiResponse<RemindersResponse>

    @POST("reminders")
    suspend fun createReminder(@Body body: SaveReminderRequest): ApiResponse<ReminderItem>

    @PUT("reminders/{id}")
    suspend fun updateReminder(@Path("id") id: Int, @Body body: SaveReminderRequest): ApiResponse<ReminderItem>

    @PATCH("reminders/{id}/toggle")
    suspend fun toggleReminder(@Path("id") id: Int, @Body body: ToggleReminderRequest): ApiResponse<ReminderItem>

    @DELETE("reminders/{id}")
    suspend fun deleteReminder(@Path("id") id: Int, @Query("userId") userId: Int): ApiResponse<JsonElement?>

    @GET("nutrition/goals")
    suspend fun getNutritionGoals(@Query("userId") userId: Int): ApiResponse<NutritionGoalDto>

    @PUT("nutrition/goals")
    suspend fun updateNutritionGoals(@Body body: UpdateNutritionGoalsRequest): ApiResponse<NutritionGoalDto>

    @GET("nutrition/foods")
    suspend fun getNutritionFoods(
        @Query("userId") userId: Int,
        @Query("search") search: String? = null
    ): ApiResponse<List<FoodCatalogItem>>

    @POST("nutrition/foods")
    suspend fun createNutritionFood(@Body body: CreateFoodRequest): ApiResponse<FoodCatalogItem>

    @Multipart
    @POST("nutrition/foods/upload-image")
    suspend fun uploadFoodImage(
        @Part photo: okhttp3.MultipartBody.Part
    ): ApiResponse<NutritionFoodImageUploadResponse>

    @GET("nutrition/daily")
    suspend fun getNutritionDaily(
        @Query("userId") userId: Int,
        @Query("date") date: String? = null
    ): ApiResponse<NutritionDailyResponse>

    @POST("nutrition/logs")
    suspend fun createNutritionLog(@Body body: CreateNutritionLogRequest): ApiResponse<NutritionLogItem>

    @DELETE("nutrition/logs/{id}")
    suspend fun deleteNutritionLog(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @POST("nutrition/water")
    suspend fun addNutritionWater(@Body body: AddNutritionWaterRequest): ApiResponse<JsonElement?>

    @DELETE("nutrition/water/{id}")
    suspend fun deleteNutritionWater(
        @Path("id") id: Int,
        @Query("userId") userId: Int
    ): ApiResponse<JsonElement?>

    @GET("nutrition/stats")
    suspend fun getNutritionStats(
        @Query("userId") userId: Int,
        @Query("range") range: String = "7d"
    ): ApiResponse<NutritionStatsResponse>

    @Multipart
    @POST("nutrition/ai-estimate")
    suspend fun estimateMealWithAi(
        @Part("userId") userId: okhttp3.RequestBody,
        @Part("description") description: okhttp3.RequestBody? = null,
        @Part photo: okhttp3.MultipartBody.Part? = null
    ): ApiResponse<AiMealEstimateResponse>
}

