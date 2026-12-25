package com.kynectia.tv.data

import kotlinx.serialization.Serializable

@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val errors: List<String>? = null
)

@Serializable
data class TvSessionData(
    val sessionId: String,
    val pinCode: String,
    val qrPayload: String,
    val expiresAt: Long
)

@Serializable
data class TvPlanFeaturesConfig(
    val allowVideoPlayback: Boolean = true,
    val allowHdOfflineMedia: Boolean = true,
    val allowInstructions: Boolean = true,
    val allowSafetyRecommendations: Boolean = true,
    val allowExerciseCatalogFilter: Boolean = true,
    val allowCustomRoutines: Boolean = true,
    val allowCyclicRoutines: Boolean = true,
    val allowProgressiveOverload: Boolean = true,
    val allowRestTimerCustomization: Boolean = true,
    val allowAiRoutineSuggestions: Boolean = false,
    val allowWorkoutHistory: Boolean = true,
    val allowBodyMeasurements: Boolean = true,
    val allowBleScale: Boolean = true,
    val allowProgressPhotos: Boolean = true,
    val allowBodyProgressCharts: Boolean = true,
    val allowNutritionModule: Boolean = true,
    val allowReminders: Boolean = true,
    val allowTvMonitor: Boolean = true,
    val allowTvRemoteMapping: Boolean = true,
    val allowMusicPlayer: Boolean = true,
    val allowSpotifyIntegration: Boolean = false,
    val allowCustomThemes: Boolean = true,
    val allowAdFreeExperience: Boolean = true,
    val allowPrioritySupport: Boolean = false,
    val maxCustomRoutines: Int? = null,
    val maxWeeklyWorkouts: Int? = null,
    val maxBodyMeasurementsPerMonth: Int? = null,
    val maxProgressPhotosPerMonth: Int? = null,
    val maxTvDevices: Int? = null,
    val maxReminders: Int? = null
)

@Serializable
data class TvSubscriptionUsage(
    val weeklyWorkoutsUsed: Int = 0
)

@Serializable
data class TvUserSubscriptionEntitlements(
    val planId: Int? = null,
    val planName: String = "Plan Mensual Pro",
    val billingCycle: String = "monthly",
    val badgeTier: String = "pro",
    val features: TvPlanFeaturesConfig = TvPlanFeaturesConfig(),
    val usage: TvSubscriptionUsage = TvSubscriptionUsage()
)

@Serializable
data class TvMediaNowPlayingPayload(
    val origin: String = "mobile",
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val sourceAppName: String? = null,
    val artworkBase64: String? = null,
    val artworkUrl: String? = null,
    val updatedAt: Long = 0L
)

@Serializable
data class SpotifyNowPlayingData(
    val connected: Boolean = false,
    val configured: Boolean = false,
    val isActive: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val deviceId: String? = null,
    val deviceName: String? = null,
    val deviceType: String? = null,
    val volumePercent: Int? = null,
    val updatedAt: Long = 0L
)

@Serializable
data class SpotifyControlRequest(
    val userId: Int = 1,
    val action: String,
    val deviceId: String? = null,
    val volumePercent: Int? = null
)

@Serializable
data class SpotifyControlResponse(
    val ok: Boolean = false,
    val isPlaying: Boolean? = null,
    val volumePercent: Int? = null,
    val deviceName: String? = null,
    val error: String? = null
)

@Serializable
data class SpotifyDeviceItem(
    val id: String = "",
    val name: String = "",
    val type: String = "Speaker",
    val isActive: Boolean = false,
    val isRestricted: Boolean = false,
    val volumePercent: Int? = null
)

@Serializable
data class SpotifyDevicesResponse(
    val devices: List<SpotifyDeviceItem> = emptyList()
)

@Serializable
data class SpotifyTransferRequest(
    val userId: Int = 1,
    val deviceId: String
)

@Serializable
data class SpotifyTransferResponse(
    val transferred: Boolean = false,
    val deviceId: String = ""
)

@Serializable
data class TvUpdateUserThemeRequest(
    val userId: Int,
    val uiTheme: String? = null,
    val themeMode: String? = null
)

@Serializable
data class TvUpdateUserThemeResponse(
    val userId: Int = 0,
    val uiTheme: String = "default",
    val themeMode: String = "dark"
)

@Serializable
data class TvRemoteCommandItem(
    val id: String = "",
    val command: String = "",
    val timestamp: Long = 0L
)

@Serializable
data class TvSessionStatus(
    val sessionId: String,
    val pinCode: String,
    val qrPayload: String? = null,
    val isPaired: Boolean = false,
    val unpairedByMobile: Boolean = false,
    val pairedAthleteName: String? = null,
    val pairedAthleteEmail: String? = null,
    val pairedAthleteId: Int? = null,
    val pairedAthleteAvatarUrl: String? = null,
    val pairedAthleteUserType: String = "atleta",
    val pairedAthleteIsDeveloper: Boolean = false,
    val isPairedUserActive: Boolean = true,
    val subscription: TvUserSubscriptionEntitlements? = null,
    val routinesVersion: Long = 0L,
    val exercisesVersion: Long = 0L,
    val bodyProgressVersion: Long = 0L,
    val remindersVersion: Long = 0L,
    val nutritionVersion: Long = 0L,
    val pairedScaleMac: String? = null,
    val pairedScaleName: String? = null,
    val userRoutines: List<WorkoutRoutine>? = null,
    val activeSession: TvActiveWorkoutSessionData? = null,
    val myRoutineIds: List<Int>? = null,
    val state: TvLiveWorkoutState? = null,
    val tvCommands: List<TvRemoteCommandItem>? = null,
    val rotateCount: Int = 0,
    val orientation: String? = null,
    val themeMode: String? = null,
    val uiTheme: String? = null,
    val mediaState: TvMediaNowPlayingPayload? = null,
    val serverNow: Long = 0L
)

@Serializable
data class TvLiveWorkoutState(
    val routineName: String,
    val exerciseName: String,
    val exerciseNameEn: String? = null,
    val demoImageUrl: String? = null,
    val demoVideoUrl: String? = null,
    val executionInstructions: String? = null,
    val safetyRecommendations: String? = null,
    val equipmentNames: List<String> = emptyList(),
    val currentExerciseIndex: Int = 0,
    val totalExercises: Int = 1,
    val currentSetNumber: Int = 1,
    val totalSets: Int = 3,
    val completedSetsCount: Int = 0,
    val completedSetNumbers: List<Int> = emptyList(),
    val reps: Int = 10,
    val weightKg: Double = 0.0,
    val isResting: Boolean = false,
    val restSecondsRemaining: Int = 60,
    val restSecondsTotal: Int = 60,
    val elapsedWorkoutSeconds: Int = 0,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val controllerSource: String? = null,
    val clientSeq: Long = 0L,
    val serverTimestamp: Long = 0L,
    val summary: TvWorkoutSummary? = null,
    val lastUpdated: Long = 0L
)

@Serializable
data class TvWorkoutSummary(
    val totalDurationSeconds: Int = 0,
    val totalSetsCompleted: Int = 0,
    val totalVolumeKg: Double = 0.0
)

@Serializable
data class TvCommandRequest(
    val sessionId: String,
    val command: String
)

@Serializable
data class TvStatePushRequest(
    val sessionId: String,
    val routineName: String,
    val exerciseName: String,
    val exerciseNameEn: String? = null,
    val demoImageUrl: String? = null,
    val demoVideoUrl: String? = null,
    val executionInstructions: String? = null,
    val safetyRecommendations: String? = null,
    val equipmentNames: List<String> = emptyList(),
    val currentExerciseIndex: Int = 0,
    val totalExercises: Int = 1,
    val currentSetNumber: Int = 1,
    val totalSets: Int = 3,
    val completedSetsCount: Int = 0,
    val completedSetNumbers: List<Int> = emptyList(),
    val reps: Int = 10,
    val weightKg: Double = 0.0,
    val isResting: Boolean = false,
    val restSecondsRemaining: Int = 0,
    val restSecondsTotal: Int = 60,
    val elapsedWorkoutSeconds: Int = 0,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val controllerSource: String = "tv"
)

@Serializable
data class TvCommandResponse(
    val command: String? = null,
    val success: Boolean = false
)

@Serializable
data class WorkoutRoutine(
    val id: Int,
    val name: String,
    val description: String? = null,
    val cover_image_url: String? = null,
    val goal: String = "Condición física general",
    val difficulty_level: String = "intermediate",
    val category: String = "Fuerza",
    val estimated_duration_minutes: Int = 45,
    val publication_status: String = "published",
    val version: Int = 1,
    val is_active: Boolean = true,
    val exercises: List<RoutineExerciseDetail> = emptyList(),
    val is_custom: Boolean = false,
    val owner_user_id: Int? = null,
    val base_routine_id: Int? = null
)

@Serializable
data class RoutineExerciseDetail(
    val id: Int = 0,
    val sequence_order: Int = 1,
    val sets: Int = 3,
    val reps: Int = 10,
    val duration_seconds: Int? = 0,
    val rest_seconds: Int = 60,
    val recommended_weight_kg: Double? = null,
    val specific_instructions: String? = null,
    val exercise_id: Int = 0,
    val exercise_name: String? = null,
    val exercise_name_en: String? = null,
    val difficulty_level: String? = null,
    val exercise_type: String? = null,
    val demo_image_url: String? = null,
    val demo_video_url: String? = null,
    val execution_instructions: String? = null,
    val safety_recommendations: String? = null,
    val equipment_names: List<String> = emptyList()
)

@Serializable
data class Exercise(
    val id: Int,
    val name: String,
    val name_en: String? = null,
    val description: String? = null,
    val execution_instructions: String? = null,
    val difficulty_level: String = "beginner",
    val exercise_type: String = "strength",
    val demo_image_url: String? = null,
    val demo_video_url: String? = null,
    val safety_recommendations: String? = null,
    val primary_muscle_group_id: Int? = null,
    val primary_muscle_name: String? = null,
    val equipment: List<EquipmentItem> = emptyList(),
    val equipment_names: List<String> = emptyList()
) {
    fun resolvedEquipmentNames(): List<String> {
        if (equipment.isNotEmpty()) return equipment.map { it.name }
        return equipment_names
    }
}

@Serializable
data class MuscleGroup(
    val id: Int,
    val name: String,
    val description: String? = null,
    val image_url: String? = null,
    val exercises_count: Int? = null
)

@Serializable
data class EquipmentItem(
    val id: Int,
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val image_url: String? = null,
    val exercises_count: Int? = null
)

@Serializable
data class CompletedSet(
    val setNumber: Int,
    val targetReps: Int,
    val completedReps: Int,
    val weightKg: Double,
    val isCompleted: Boolean = true,
    val exerciseId: Int? = null,
    val exerciseName: String? = null,
    val restSeconds: Int = 60
)

@Serializable
data class WorkoutSummaryResult(
    val routineId: Int,
    val routineName: String,
    val durationSeconds: Int,
    val totalSetsCompleted: Int,
    val totalVolumeKg: Double,
    val exerciseSummaries: List<ExerciseSummaryItem> = emptyList()
)

@Serializable
data class ExerciseSummaryItem(
    val exerciseId: Int,
    val exerciseName: String,
    val setsCompleted: Int,
    val topWeightKg: Double
)

@Serializable
data class TvCompletedSetPayload(
    val exerciseId: Int? = null,
    val exerciseName: String,
    val exerciseImageUrl: String? = null,
    val setNumber: Int,
    val reps: Int,
    val weightKg: Double,
    val restSeconds: Int = 60,
    val isCompleted: Boolean = true
)

@Serializable
data class TvActiveWorkoutSessionData(
    val id: Int,
    val user_id: Int,
    val routine_id: Int? = null,
    val routine_name: String,
    val status: String = "in_progress",
    val started_at: String? = null,
    val duration_seconds: Int = 0,
    val source: String? = null,
    val notes: String? = null
)

@Serializable
data class TvActiveWorkoutSessionResponse(
    val hasActiveSession: Boolean = false,
    val session: TvActiveWorkoutSessionData? = null
)

@Serializable
data class TvStartWorkoutSessionRequest(
    val userId: Int? = null,
    val routineId: Int? = null,
    val routineName: String,
    val source: String = "tv",
    val notes: String? = null
)

@Serializable
data class TvCancelWorkoutSessionRequest(
    val userId: Int? = null,
    val sessionId: Int? = null
)

@Serializable
data class TvFinishWorkoutSessionRequest(
    val userId: Int? = null,
    val sessionId: Int? = null,
    val routineId: Int? = null,
    val routineName: String,
    val coverImageUrl: String? = null,
    val durationSeconds: Int,
    val totalSetsCompleted: Int,
    val totalVolumeKg: Double,
    val source: String = "tv_standalone",
    val notes: String? = null,
    val sets: List<TvCompletedSetPayload> = emptyList()
)

@Serializable
data class TvLastExerciseSetPerformance(
    val set_number: Int = 1,
    val weight_kg: Double = 0.0,
    val reps: Int = 10,
    val rest_seconds: Int = 60
)

@Serializable
data class TvLastExercisePerformance(
    val exercise_id: Int? = null,
    val exercise_name: String,
    val last_weight_kg: Double = 0.0,
    val last_reps: Int = 10,
    val last_rest_seconds: Int = 60,
    val completed_at: String? = null,
    val last_sets: List<TvLastExerciseSetPerformance> = emptyList()
)

@Serializable
data class TvWorkoutSessionSetDetail(
    val id: Int = 0,
    val session_id: Int = 0,
    val exercise_id: Int? = null,
    val exercise_name: String = "",
    val exercise_image_url: String? = null,
    val set_number: Int = 1,
    val reps: Int = 10,
    val weight_kg: Double = 0.0,
    val rest_seconds: Int = 60,
    val is_completed: Boolean = true
)

@Serializable
data class TvWorkoutHistoryExerciseGroup(
    val exerciseId: Int? = null,
    val exerciseName: String,
    val exerciseImageUrl: String? = null,
    val setsCount: Int = 0,
    val sets: List<TvWorkoutSessionSetDetail> = emptyList()
)

@Serializable
data class TvSaveExerciseThumbnailRequest(
    val imageBase64: String
)

@Serializable
data class TvSyncStatusData(
    val isUserActive: Boolean = true,
    val checkedUserId: Int? = null,
    val subscription: TvUserSubscriptionEntitlements? = null,
    val uiTheme: String? = null,
    val themeMode: String? = null,
    val userType: String = "atleta",
    val isDeveloper: Boolean = false,
    val avatarUrl: String? = null,
    val mobileSessionActive: Boolean = true,
    val appConnectionMode: String = "internet",
    val cyclicRoutinesEnabled: Boolean = false,
    val lastCompletedRoutineId: Int? = null,
    val lastCompletedRoutineName: String? = null
)

@Serializable
data class TvMyRoutineOrderItem(
    val routineId: Int,
    val baseRoutineId: Int? = null,
    val isCustomCopy: Boolean = false,
    val routineName: String = "",
    val sortOrder: Int = 0,
    val addedAt: String? = null
)

@Serializable
data class TvMyRoutinesResponse(
    val routineIds: List<Int> = emptyList(),
    val baseRoutineIds: List<Int> = emptyList(),
    val items: List<TvMyRoutineOrderItem> = emptyList(),
    val myRoutines: List<WorkoutRoutine> = emptyList(),
    val cyclicRoutinesEnabled: Boolean = false,
    val lastCompletedRoutineId: Int? = null,
    val lastCompletedRoutineName: String? = null,
    val lastCompletedAt: String? = null,
    val lastCompletedDate: String? = null,
    val suggestedNextRoutineId: Int? = null,
    val suggestedNextRoutineName: String? = null,
    val suggestedNextPosition: Int? = null
)

@Serializable
data class TvUpdateMyRoutineExerciseItem(
    val exerciseId: Int,
    val sequenceOrder: Int,
    val sets: Int,
    val reps: Int,
    val durationSeconds: Int = 0,
    val restSeconds: Int = 60,
    val recommendedWeightKg: Double = 0.0,
    val specificInstructions: String? = null
)

@Serializable
data class TvUpdateMyRoutineExercisesRequest(
    val userId: Int? = null,
    val name: String? = null,
    val exercises: List<TvUpdateMyRoutineExerciseItem>
)

@Serializable
data class TvUpdateMyRoutineExercisesResponse(
    val routine: WorkoutRoutine? = null,
    val myRoutines: TvMyRoutinesResponse? = null
)

@Serializable
data class TvAddMyRoutineRequest(
    val userId: Int? = null,
    val routineId: Int
)

@Serializable
data class TvReorderMyRoutinesRequest(
    val userId: Int? = null,
    val routineIds: List<Int>
)

@Serializable
data class TvCyclicRoutinesSettingRequest(
    val userId: Int? = null,
    val enabled: Boolean
)

@Serializable
data class TvSaveExerciseThumbnailResponse(
    val exerciseId: Int,
    val demoImageUrl: String,
    val saved: Boolean = true
)

@Serializable
data class TvWorkoutHistoryItem(
    val id: Int,
    val user_id: Int,
    val routine_id: Int? = null,
    val routine_name: String,
    val cover_image_url: String? = null,
    val total_exercises_completed: Int = 0,
    val status: String,
    val started_at: String? = null,
    val ended_at: String? = null,
    val duration_seconds: Int = 0,
    val total_volume_kg: Double = 0.0,
    val total_sets_completed: Int = 0,
    val source: String? = null,
    val notes: String? = null,
    val created_at: String? = null,
    val exercises: List<TvWorkoutHistoryExerciseGroup> = emptyList(),
    val sets: List<TvWorkoutSessionSetDetail> = emptyList()
)

@Serializable
data class TvAdsSettingsDto(
    val enabled: Boolean = true,
    val intervalSeconds: Int = 300,
    val minDisplaySeconds: Int = 5,
    val showOnMobile: Boolean = true,
    val showOnTv: Boolean = true
)

@Serializable
data class TvAdItem(
    val id: Int,
    val title: String,
    val description: String? = null,
    val media_url: String,
    val destination_url: String? = null,
    val placement: String = "interstitial_workout",
    val priority: Int = 1,
    val starts_at: String? = null,
    val ends_at: String? = null,
    val is_active: Boolean = true,
    val impressions_count: Int = 0,
    val clicks_count: Int = 0
)

@Serializable
data class TvActiveAdsResponse(
    val settings: TvAdsSettingsDto = TvAdsSettingsDto(),
    val ads: List<TvAdItem> = emptyList()
)

