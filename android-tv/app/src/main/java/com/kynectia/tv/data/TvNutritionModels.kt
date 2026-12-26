package com.kynectia.tv.data

import kotlinx.serialization.Serializable

@Serializable
data class TvNutritionGoalDto(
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
data class TvFoodCatalogItem(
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
    val fiber_g: Double = 0.0
)

@Serializable
data class TvNutritionLogItem(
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
data class TvNutritionWaterLogItem(
    val id: Int = 0,
    val amount_ml: Int = 250,
    val created_at: String? = null
)

@Serializable
data class TvNutritionTotalsDto(
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val water_ml: Int = 0
)

@Serializable
data class TvNutritionDailyResponse(
    val date: String = "",
    val goal: TvNutritionGoalDto = TvNutritionGoalDto(),
    val totals: TvNutritionTotalsDto = TvNutritionTotalsDto(),
    val logs: List<TvNutritionLogItem> = emptyList(),
    val water_logs: List<TvNutritionWaterLogItem> = emptyList(),
    val nutrition_version: Long = 0L
)

@Serializable
data class TvNutritionStatsPoint(
    val date: String = "",
    val calories: Double = 0.0,
    val protein_g: Double = 0.0,
    val carbs_g: Double = 0.0,
    val fat_g: Double = 0.0,
    val fiber_g: Double = 0.0,
    val water_ml: Int = 0
)

@Serializable
data class TvNutritionStatsSummary(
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
data class TvNutritionStatsResponse(
    val range: String = "7d",
    val days: Int = 7,
    val goal: TvNutritionGoalDto = TvNutritionGoalDto(),
    val series: List<TvNutritionStatsPoint> = emptyList(),
    val summary: TvNutritionStatsSummary = TvNutritionStatsSummary()
)

@Serializable
data class TvCreateNutritionLogRequest(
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
data class TvAddNutritionWaterRequest(
    val user_id: Int,
    val log_date: String,
    val amount_ml: Int
)

@Serializable
data class TvUpdateNutritionGoalsRequest(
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
