package com.kynectia.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ApiResponse<T>(
    val success: Boolean,
    val message: String? = null,
    val data: T? = null,
    val errors: List<String>? = null,
    val meta: PaginationMeta? = null
)

@Serializable
data class PaginationMeta(
    val page: Int = 1,
    val limit: Int = 10,
    val total: Int = 0,
    val totalPages: Int = 1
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
    val secondary_muscles: List<MuscleGroup> = emptyList(),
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
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class GoogleConfigData(
    val configured: Boolean = false,
    val webClientId: String = "",
    val source: String? = null
)

@Serializable
data class GoogleLoginRequest(
    val idToken: String
)

@Serializable
data class OnboardingRequest(
    val fullName: String? = null,
    val phone: String? = null,
    val birthDate: String? = null,
    val gender: String = "unspecified",
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val targetWeightKg: Double? = null,
    val fitnessGoal: String = "hypertrophy",
    val fitnessLevel: String = "beginner",
    val activityLevel: String = "moderate",
    val trainingDaysPerWeek: Int? = 4,
    val preferredSessionMinutes: Int? = 60,
    val trainingLocation: String = "gym",
    val injuriesNotes: String? = null,
    val healthNotes: String? = null
)

@Serializable
data class LoginResponseData(
    val user: UserProfile? = null,
    val admin: UserProfile? = null,
    val token: String,
    val isNewUser: Boolean = false
)

@Serializable
data class UserProfile(
    val id: Int = 1,
    val email: String = "atleta@kynectia.com",
    val fullName: String? = "Atleta Kynectia",
    val phone: String? = null,
    val avatarUrl: String? = null,
    val birthDate: String? = null,
    val gender: String = "unspecified",
    val fitnessGoal: String? = "hypertrophy",
    val fitnessLevel: String? = null,
    val activityLevel: String? = null,
    val heightCm: Double? = 178.0,
    val weightKg: Double? = 76.5,
    val targetWeightKg: Double? = null,
    val trainingDaysPerWeek: Int? = null,
    val preferredSessionMinutes: Int? = null,
    val trainingLocation: String? = null,
    val injuriesNotes: String? = null,
    val healthNotes: String? = null,
    val authProvider: String = "manual",
    val onboardingCompleted: Boolean = true,
    val userType: String = "atleta",
    val isDeveloper: Boolean = false,
    val planName: String? = null,
    val badgeTier: String? = null,
    val subscription: UserSubscriptionEntitlements? = null
)

@Serializable
data class CompletedSet(
    val setNumber: Int,
    val targetReps: Int = 10,
    val completedReps: Int,
    val weightKg: Double,
    val isCompleted: Boolean = true
)

@Serializable
data class CompletedExerciseSummary(
    val exerciseId: Int,
    val exerciseName: String,
    val sets: List<CompletedSet>
)

@Serializable
data class WorkoutSummaryResult(
    val routineId: Int,
    val routineName: String,
    val totalDurationSeconds: Int,
    val totalSetsCompleted: Int,
    val totalVolumeKg: Double,
    val exercisesSummary: List<CompletedExerciseSummary>,
    val coverImageUrl: String? = null
)

@Serializable
data class TvPairRequest(
    val pinCode: String? = null,
    val sessionId: String? = null,
    val athleteName: String? = null,
    val athleteEmail: String? = null,
    val athleteId: Int? = null,
    val userRoutines: List<WorkoutRoutine>? = null,
    val themeMode: String? = null
)

@Serializable
data class TvPairResponse(
    val sessionId: String,
    val pinCode: String,
    val isPaired: Boolean,
    val pairedAthleteName: String? = null,
    val pairedAthleteEmail: String? = null,
    val userRoutinesCount: Int? = 0,
    val activeSession: ActiveWorkoutSessionData? = null,
    val myRoutineIds: List<Int>? = null,
    val mediaState: TvMediaNowPlayingPayload? = null,
    val state: TvRemoteLiveStateSnapshot? = null
)

@Serializable
data class TvRemoteLiveStateSnapshot(
    val routineName: String = "",
    val exerciseName: String = "",
    val currentExerciseIndex: Int = 0,
    val totalExercises: Int = 0,
    val currentSetNumber: Int = 1,
    val totalSets: Int = 1,
    val completedSetsCount: Int = 0,
    val completedSetNumbers: List<Int> = emptyList(),
    val reps: Int = 0,
    val weightKg: Double = 0.0,
    val isResting: Boolean = false,
    val restSecondsRemaining: Int = 0,
    val restSecondsTotal: Int = 60,
    val elapsedWorkoutSeconds: Int = 0,
    val isPaused: Boolean = false,
    val isFinished: Boolean = false,
    val controllerSource: String? = null
)

@Serializable
data class TvLiveWorkoutPayload(
    val sessionId: String,
    val routineName: String,
    val exerciseName: String,
    val exerciseNameEn: String? = null,
    val demoImageUrl: String? = null,
    val demoVideoUrl: String? = null,
    val executionInstructions: String? = null,
    val safetyRecommendations: String? = null,
    val equipmentNames: List<String> = emptyList(),
    val currentExerciseIndex: Int,
    val totalExercises: Int,
    val currentSetNumber: Int,
    val totalSets: Int,
    val completedSetsCount: Int = 0,
    val completedSetNumbers: List<Int> = emptyList(),
    val reps: Int,
    val weightKg: Double,
    val isResting: Boolean,
    val restSecondsRemaining: Int,
    val restSecondsTotal: Int,
    val elapsedWorkoutSeconds: Int,
    val isPaused: Boolean,
    val isFinished: Boolean,
    val controllerSource: String = "mobile",
    val clientSeq: Long = 0L,
    val summary: TvWorkoutSummaryPayload? = null
)

@Serializable
data class TvWorkoutSummaryPayload(
    val totalDurationSeconds: Int,
    val totalSetsCompleted: Int,
    val totalVolumeKg: Double
)

@Serializable
data class TvRemoteCommandItem(
    val id: String,
    val command: String,
    val timestamp: Long = 0L
)

@Serializable
data class TvConsumeCommandsResponse(
    val commands: List<TvRemoteCommandItem> = emptyList()
)

@Serializable
data class TvRotateRequest(
    val orientation: String? = null
)

@Serializable
data class TvRotateResponse(
    val rotateCount: Int = 0,
    val orientation: String? = null
)

@Serializable
data class TvThemeRequest(
    val themeMode: String
)

@Serializable
data class TvThemeResponse(
    val themeMode: String
)

@Serializable
data class TvMediaControlRequest(
    val action: String
)

@Serializable
data class TvMediaControlResponse(
    val action: String,
    val sent: Boolean = true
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
data class PlanFeaturesConfig(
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
data class SubscriptionUsage(
    val weeklyWorkoutsUsed: Int = 0
)

@Serializable
data class UserSubscriptionEntitlements(
    val planId: Int? = null,
    val planName: String = "Plan Mensual Pro",
    val billingCycle: String = "monthly",
    val badgeTier: String = "pro",
    val features: PlanFeaturesConfig = PlanFeaturesConfig(),
    val usage: SubscriptionUsage = SubscriptionUsage()
)

@Serializable
data class SyncStatusData(
    val routinesVersion: Long = 0L,
    val exercisesVersion: Long = 0L,
    val usersVersion: Long = 0L,
    val bodyProgressVersion: Long = 0L,
    val remindersVersion: Long = 0L,
    val nutritionVersion: Long = 0L,
    val isUserActive: Boolean = true,
    val checkedUserId: Int? = null,
    val subscription: UserSubscriptionEntitlements? = null,
    val uiTheme: String? = null,
    val themeMode: String? = null,
    val userType: String = "atleta",
    val isDeveloper: Boolean = false,
    val appConnectionMode: String = "internet",
    val cyclicRoutinesEnabled: Boolean = false,
    val lastCompletedRoutineId: Int? = null,
    val lastCompletedRoutineName: String? = null,
    val myRoutineIds: List<Int>? = null,
    val pairedScaleMac: String? = null,
    val pairedScaleName: String? = null,
    val serverTime: Long = 0L
)

@Serializable
data class MyRoutineOrderItem(
    val routineId: Int,
    val baseRoutineId: Int? = null,
    val isCustomCopy: Boolean = false,
    val routineName: String = "",
    val sortOrder: Int = 0,
    val addedAt: String? = null
)

@Serializable
data class MyRoutinesResponse(
    val routineIds: List<Int> = emptyList(),
    val baseRoutineIds: List<Int> = emptyList(),
    val items: List<MyRoutineOrderItem> = emptyList(),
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
data class UpdateMyRoutineExerciseItem(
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
data class UpdateMyRoutineExercisesRequest(
    val userId: Int? = null,
    val name: String? = null,
    val exercises: List<UpdateMyRoutineExerciseItem>
)

@Serializable
data class UpdateMyRoutineExercisesResponse(
    val routine: WorkoutRoutine? = null,
    val myRoutines: MyRoutinesResponse? = null
)

@Serializable
data class AddMyRoutineRequest(
    val userId: Int? = null,
    val routineId: Int
)

@Serializable
data class ReorderMyRoutinesRequest(
    val userId: Int? = null,
    val routineIds: List<Int>
)

@Serializable
data class CyclicRoutinesSettingRequest(
    val userId: Int? = null,
    val enabled: Boolean
)

@Serializable
data class UpdateUserThemeRequest(
    val userId: Int,
    val uiTheme: String? = null,
    val themeMode: String? = null
)

@Serializable
data class UpdateUserThemeResponse(
    val userId: Int = 0,
    val uiTheme: String = "default",
    val themeMode: String = "dark"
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
    val deviceId: String? = null
)

@Serializable
data class SpotifyControlResponse(
    val ok: Boolean = false,
    val isPlaying: Boolean? = null,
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
data class ActiveWorkoutSessionData(
    val id: Int,
    val user_id: Int,
    val routine_id: Int? = null,
    val routine_name: String,
    val status: String,
    val started_at: String? = null,
    val duration_seconds: Int = 0,
    val source: String? = null,
    val notes: String? = null
)

@Serializable
data class ActiveWorkoutSessionResponse(
    val hasActiveSession: Boolean = false,
    val session: ActiveWorkoutSessionData? = null
)

@Serializable
data class StartWorkoutSessionRequest(
    val userId: Int? = null,
    val routineId: Int? = null,
    val routineName: String,
    val source: String = "mobile",
    val notes: String? = null
)

@Serializable
data class CompletedSetItemPayload(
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
data class FinishWorkoutSessionRequest(
    val userId: Int? = null,
    val sessionId: Int? = null,
    val routineId: Int? = null,
    val routineName: String,
    val coverImageUrl: String? = null,
    val durationSeconds: Int,
    val totalSetsCompleted: Int,
    val totalVolumeKg: Double,
    val source: String = "mobile",
    val notes: String? = null,
    val sets: List<CompletedSetItemPayload> = emptyList()
)

@Serializable
data class CancelWorkoutSessionRequest(
    val userId: Int? = null,
    val sessionId: Int? = null
)

@Serializable
data class LastExerciseSetPerformance(
    val set_number: Int = 1,
    val weight_kg: Double = 0.0,
    val reps: Int = 10,
    val rest_seconds: Int = 60
)

@Serializable
data class LastExercisePerformance(
    val exercise_id: Int? = null,
    val exercise_name: String,
    val last_weight_kg: Double = 0.0,
    val last_reps: Int = 10,
    val last_rest_seconds: Int = 60,
    val completed_at: String? = null,
    val last_sets: List<LastExerciseSetPerformance> = emptyList()
)

@Serializable
data class WorkoutSessionSetDetail(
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
data class WorkoutHistoryExerciseGroup(
    val exerciseId: Int? = null,
    val exerciseName: String = "",
    val exerciseImageUrl: String? = null,
    val setsCount: Int = 0,
    val sets: List<WorkoutSessionSetDetail> = emptyList()
)

@Serializable
data class SaveExerciseThumbnailRequest(
    val imageBase64: String
)

@Serializable
data class SaveExerciseThumbnailResponse(
    val exerciseId: Int,
    val demoImageUrl: String,
    val saved: Boolean = true
)

@Serializable
data class WorkoutHistoryItem(
    val id: Int,
    val user_id: Int,
    val routine_id: Int? = null,
    val routine_name: String,
    val cover_image_url: String? = null,
    val status: String,
    val started_at: String? = null,
    val ended_at: String? = null,
    val duration_seconds: Int = 0,
    val total_volume_kg: Double = 0.0,
    val total_sets_completed: Int = 0,
    val total_exercises_completed: Int = 0,
    val source: String? = null,
    val notes: String? = null,
    val created_at: String? = null,
    val exercises: List<WorkoutHistoryExerciseGroup> = emptyList(),
    val sets: List<WorkoutSessionSetDetail> = emptyList()
)

@Serializable
data class AdsSettingsDto(
    val enabled: Boolean = true,
    val intervalSeconds: Int = 300,
    val minDisplaySeconds: Int = 5,
    val showOnMobile: Boolean = true,
    val showOnTv: Boolean = true
)

@Serializable
data class AdItem(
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
data class ActiveAdsResponse(
    val settings: AdsSettingsDto = AdsSettingsDto(),
    val ads: List<AdItem> = emptyList()
)

@Serializable
data class RegisterFcmTokenRequest(
    val token: String,
    val platform: String = "mobile",
    val deviceName: String? = null,
    val appVersion: String? = null
)

@Serializable
data class NotificationPreferencesDto(
    val new_routines: Boolean = true,
    val new_exercises: Boolean = true,
    val promotions: Boolean = true,
    val plan_alerts: Boolean = true
)

@Serializable
data class NotificationInboxItem(
    val id: Int,
    val title: String,
    val body: String,
    val image_url: String? = null,
    val category: String = "announcement",
    val action_type: String = "none",
    val action_target: String? = null,
    val sent_at: String = "",
    val is_read: Boolean = false
)

@Serializable
data class NotificationInboxResponse(
    val items: List<NotificationInboxItem> = emptyList(),
    val unreadCount: Int = 0
)

@Serializable
data class MarkNotificationsReadRequest(
    val ids: List<Int>
)

@Serializable
data class ReminderItem(
    val id: Int = 0,
    val user_id: Int = 0,
    val title: String = "",
    val description: String? = null,
    val category: String = "custom",
    val hour: Int = 8,
    val minute: Int = 0,
    val days_of_week: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val interval_minutes: Int? = null,
    val end_hour: Int? = null,
    val end_minute: Int? = null,
    val sound_enabled: Boolean = true,
    val vibration_enabled: Boolean = true,
    val is_alarm_style: Boolean = false,
    val notify_on_tv: Boolean = false,
    val linked_routine_id: Int? = null,
    val linked_routine_name: String? = null,
    val is_enabled: Boolean = true
)

@Serializable
data class RemindersResponse(
    val items: List<ReminderItem> = emptyList(),
    val reminders_version: Long = 0L,
    val allow_reminders: Boolean = true,
    val max_reminders: Int? = null
)

@Serializable
data class SaveReminderRequest(
    val user_id: Int,
    val title: String,
    val description: String? = null,
    val category: String = "custom",
    val hour: Int,
    val minute: Int,
    val days_of_week: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val interval_minutes: Int? = null,
    val end_hour: Int? = null,
    val end_minute: Int? = null,
    val sound_enabled: Boolean = true,
    val vibration_enabled: Boolean = true,
    val is_alarm_style: Boolean = false,
    val notify_on_tv: Boolean = false,
    val linked_routine_id: Int? = null,
    val is_enabled: Boolean = true
)

@Serializable
data class ToggleReminderRequest(
    val user_id: Int,
    val is_enabled: Boolean
)



