package com.kynectia.app.data.model

import kotlinx.serialization.Serializable

@Serializable
data class BodyMeasurementEntry(
    val id: Int = 0,
    val user_id: Int = 0,
    val weight_kg: Double? = null,
    val body_fat_pct: Double? = null,
    val muscle_mass_kg: Double? = null,
    val neck_cm: Double? = null,
    val shoulders_cm: Double? = null,
    val chest_cm: Double? = null,
    val waist_cm: Double? = null,
    val abdomen_cm: Double? = null,
    val hips_cm: Double? = null,
    val left_arm_cm: Double? = null,
    val right_arm_cm: Double? = null,
    val left_thigh_cm: Double? = null,
    val right_thigh_cm: Double? = null,
    val left_calf_cm: Double? = null,
    val right_calf_cm: Double? = null,
    val source: String = "manual",
    val scale_name: String? = null,
    val scale_mac: String? = null,
    val notes: String? = null,
    val photo_front_url: String? = null,
    val photo_side_url: String? = null,
    val photo_side_right_url: String? = null,
    val photo_back_url: String? = null,
    val measured_at: String = "",
    val created_at: String = ""
)

@Serializable
data class BodyProgressSummary(
    val total_entries: Int = 0,
    val latest_weight_kg: Double? = null,
    val previous_weight_kg: Double? = null,
    val weight_delta_kg: Double? = null,
    val target_weight_kg: Double? = null,
    val height_cm: Double? = null
)

@Serializable
data class PairedBleScaleDto(
    val mac_address: String = "",
    val name: String = "Báscula Bluetooth"
)

@Serializable
data class SavePairedBleScaleRequest(
    val user_id: Int,
    val mac_address: String? = null,
    val name: String? = null
)

@Serializable
data class BodyProgressResponse(
    val items: List<BodyMeasurementEntry> = emptyList(),
    val summary: BodyProgressSummary = BodyProgressSummary(),
    val paired_scale: PairedBleScaleDto? = null,
    val body_progress_version: Long = 0L
)

@Serializable
data class CreateBodyMeasurementRequest(
    val user_id: Int,
    val weight_kg: Double? = null,
    val body_fat_pct: Double? = null,
    val muscle_mass_kg: Double? = null,
    val neck_cm: Double? = null,
    val shoulders_cm: Double? = null,
    val chest_cm: Double? = null,
    val waist_cm: Double? = null,
    val abdomen_cm: Double? = null,
    val hips_cm: Double? = null,
    val left_arm_cm: Double? = null,
    val right_arm_cm: Double? = null,
    val left_thigh_cm: Double? = null,
    val right_thigh_cm: Double? = null,
    val left_calf_cm: Double? = null,
    val right_calf_cm: Double? = null,
    val source: String = "manual",
    val scale_name: String? = null,
    val scale_mac: String? = null,
    val notes: String? = null,
    val photo_front_url: String? = null,
    val photo_side_url: String? = null,
    val photo_side_right_url: String? = null,
    val photo_back_url: String? = null
)

@Serializable
data class ProgressPhotoUploadResponse(
    val file_path: String = "",
    val filename: String = "",
    val size: Long = 0L,
    val mime_type: String = "image/webp"
)
