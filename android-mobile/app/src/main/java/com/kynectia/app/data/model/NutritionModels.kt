package com.kynectia.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class NutritionGoalDto(
    val user_id: Int = 0,
    val daily_calories: Int = 2200,
    val protein_g: Double = 140.0,
    val carbs_g: Double = 230.0,
    val fat_g: Double = 70.0,
    val fiber_g: Double = 30.0,
    val water_ml: Int = 2500,
    val meal_slots: List<String> = listOf("Desayuno", "Almuerzo", "Cena", "Snacks"),
    val calc_formula: String = "mifflin_st_jeor",
    val is_auto_calculated: Boolean = true
)

@Serializable
data class FoodCatalogItem(
    val id: Int = 0,
    val name: String = "",
    val brand: String? = null,
    val owner_user_id: Int? = null,
    val serving_size: Double = 100.0,
    val serving_unit: String = "g",
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val image_url: String? = null
)

@Serializable
data class NutritionLogItem(
    val id: Int = 0,
    val user_id: Int = 0,
    val log_date: String = "",
    val meal_type: String = "lunch",
    val food_id: Int? = null,
    val food_name: String = "",
    val quantity: Double = 1.0,
    val unit: String = "porción",
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val source: String = "manual",
    val photo_url: String? = null,
    val notes: String? = null,
    val created_at: String? = null
)

@Serializable
data class NutritionWaterLogItem(
    val id: Int = 0,
    val amount_ml: Int = 250,
    val created_at: String? = null
)

@Serializable
data class NutritionTotalsDto(
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val water_ml: Int = 0
)

@Serializable
data class NutritionDailyResponse(
    val date: String = "",
    val goal: NutritionGoalDto = NutritionGoalDto(),
    val totals: NutritionTotalsDto = NutritionTotalsDto(),
    val logs: List<NutritionLogItem> = emptyList(),
    val water_logs: List<NutritionWaterLogItem> = emptyList(),
    val nutrition_version: Long = 0L
)

@Serializable
data class NutritionStatsPoint(
    val date: String = "",
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val water_ml: Int = 0
)

@Serializable
data class NutritionStatsSummary(
    val days_logged: Int = 0,
    val days_on_target: Int = 0,
    val avg_calories: Double = 0.0,
    val avg_protein_g: Double = 0.0,
    val avg_carbs_g: Double = 0.0,
    val avg_fat_g: Double = 0.0,
    val avg_water_ml: Int = 0,
    val protein_pct: Int = 0,
    val carbs_pct: Int = 0,
    val fat_pct: Int = 0
)

@Serializable
data class NutritionStatsResponse(
    val range: String = "7d",
    val days: Int = 7,
    val goal: NutritionGoalDto = NutritionGoalDto(),
    val series: List<NutritionStatsPoint> = emptyList(),
    val summary: NutritionStatsSummary = NutritionStatsSummary()
)

@Serializable
data class CreateNutritionLogRequest(
    val user_id: Int,
    val log_date: String,
    val meal_type: String,
    val food_id: Int? = null,
    val food_name: String,
    val quantity: Double = 1.0,
    val unit: String = "porción",
    val calories: Double,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val source: String = "manual",
    val photo_url: String? = null,
    val notes: String? = null
)

@Serializable
data class AddNutritionWaterRequest(
    val user_id: Int,
    val log_date: String,
    val amount_ml: Int
)

@Serializable
data class UpdateNutritionGoalsRequest(
    val user_id: Int,
    val recalculate: Boolean = false,
    val daily_calories: Int? = null,
    val protein_g: Double? = null,
    val carbs_g: Double? = null,
    val fat_g: Double? = null,
    val fiber_g: Double? = null,
    val water_ml: Int? = null,
    val meal_slots: List<String>? = null,
    val calc_formula: String? = null
)

@Serializable
data class CreateFoodRequest(
    val user_id: Int,
    val name: String,
    val serving_size: Double = 100.0,
    val serving_unit: String = "g",
    val calories: Double,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val image_url: String? = null
)

@Serializable
data class NutritionFoodImageUploadResponse(
    val file_path: String = "",
    val filename: String = "",
    val size: Long = 0L
)

@Serializable
data class AiMealEstimateResponse(
    val food_name: String = "",
    val serving_description: String = "1 porción",
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val confidence: String = "media",
    val notes: String = "",
    val photo_url: String? = null,
    val source: String = "ai_text",
    val model: String? = null
)
