package com.kynectia.tv.utils

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvLocalMediaCache
import com.kynectia.tv.data.TvSaveExerciseThumbnailRequest
import com.kynectia.tv.data.TvTrainingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Extrae automáticamente una captura (fotograma) del video demostrativo en Android TV
 * cuando un ejercicio no tiene imagen demostrativa, la guarda en el almacenamiento local
 * de la TV (compatible con Modo Local sin conexión) y, si hay conexión al servidor,
 * la persiste en PostgreSQL como `demo_image_url` del ejercicio.
 */
object TvVideoThumbnailManager {
    private const val TAG = "TvVideoThumbnailManager"
    private const val MAX_DIM_PX = 960

    /** Mapa reactivo Compose: exerciseId -> URL remota o URI local file:// */
    val capturedThumbnails = mutableStateMapOf<Int, String>()

    private val perExerciseLocks = ConcurrentHashMap<Int, Mutex>()
    private val uploadedExerciseIds = ConcurrentHashMap.newKeySet<Int>()

    /**
     * Devuelve la URL/URI efectiva para pintar en Coil (`AsyncImage`), priorizando
     * el archivo local en TV si existe.
     */
    fun resolveEffectiveImageUrl(
        exerciseId: Int,
        demoImageUrl: String?
    ): String? {
        if (!demoImageUrl.isNullOrBlank()) {
            return TvApiClient.resolveMediaUrl(demoImageUrl)
        }
        val cached = capturedThumbnails[exerciseId]
        if (!cached.isNullOrBlank()) {
            return if (cached.startsWith("file://")) cached else TvApiClient.resolveMediaUrl(cached)
        }
        val localCaptured = TvLocalMediaCache.getCapturedThumbnailUri(exerciseId)
        if (!localCaptured.isNullOrBlank()) {
            return localCaptured
        }
        return null
    }

    /**
     * Devuelve el valor adecuado para persistir en historial / payloads (ruta relativa del servidor
     * o URI local si estamos en Modo Local puro).
     */
    fun resolvePersistedImageUrl(exerciseId: Int, demoImageUrl: String?): String? {
        if (!demoImageUrl.isNullOrBlank()) return demoImageUrl
        val cached = capturedThumbnails[exerciseId]
        if (!cached.isNullOrBlank()) {
            if (!TvTrainingRepository.isLocalOnlyMode.value && cached.startsWith("file://")) {
                return null
            }
            return cached
        }
        return if (TvTrainingRepository.isLocalOnlyMode.value) {
            TvLocalMediaCache.getCapturedThumbnailUri(exerciseId)
        } else {
            null
        }
    }

    /**
     * Captura un fotograma del video asignado (local o remoto) si el ejercicio no tiene imagen,
     * lo guarda localmente en la TV y, cuando no está en Modo Local puro, lo persiste en el backend.
     */
    suspend fun ensureThumbnailFromVideo(
        context: Context,
        exerciseId: Int,
        demoImageUrl: String?,
        demoVideoUrl: String?
    ): String? = withContext(Dispatchers.IO) {
        if (exerciseId <= 0) return@withContext null
        if (!demoImageUrl.isNullOrBlank()) {
            return@withContext demoImageUrl
        }
        if (demoVideoUrl.isNullOrBlank()) {
            return@withContext null
        }

        TvLocalMediaCache.init(context)

        val lock = perExerciseLocks.computeIfAbsent(exerciseId) { Mutex() }
        lock.withLock {
            val existing = capturedThumbnails[exerciseId]
            val isLocalOnly = TvTrainingRepository.isLocalOnlyMode.value
            if (!existing.isNullOrBlank() && (isLocalOnly || uploadedExerciseIds.contains(exerciseId))) {
                return@withLock existing
            }

            // 1. Verificar si ya tenemos la captura guardada en disco local de la TV
            var jpegBytes = TvLocalMediaCache.readCapturedThumbnailBytes(exerciseId)
            val existingLocalUri = TvLocalMediaCache.getCapturedThumbnailUri(exerciseId)
            if (jpegBytes != null && !existingLocalUri.isNullOrBlank() && capturedThumbnails[exerciseId].isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    capturedThumbnails[exerciseId] = existingLocalUri
                }
            }

            // 2. Si no existe aún, extraer un fotograma desde el video (local file:// o HTTP)
            if (jpegBytes == null) {
                val resolvedVideoSource = TvApiClient.resolveMediaUrl(demoVideoUrl)
                    ?: if (!isLocalOnly) TvApiClient.resolveRemoteMediaUrl(demoVideoUrl) else null
                if (resolvedVideoSource.isNullOrBlank()) return@withLock null

                jpegBytes = extractVideoFrameJpeg(resolvedVideoSource)
                if (jpegBytes == null || jpegBytes.size < 512) {
                    return@withLock null
                }

                val savedLocalUri = TvLocalMediaCache.saveCapturedThumbnail(
                    exerciseId = exerciseId,
                    remoteImageUrl = null,
                    jpegBytes = jpegBytes
                )
                if (!savedLocalUri.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        capturedThumbnails[exerciseId] = savedLocalUri
                    }
                }
            }

            // 3. Si estamos conectados (no en Modo Local puro), persistir en PostgreSQL como demo_image_url
            if (!isLocalOnly && !uploadedExerciseIds.contains(exerciseId)) {
                try {
                    val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                    val response = TvApiClient.getService().saveExerciseThumbnail(
                        id = exerciseId,
                        body = TvSaveExerciseThumbnailRequest(imageBase64 = "data:image/jpeg;base64,$base64")
                    )
                    val savedServerPath = response.data?.demoImageUrl
                    if (response.success && !savedServerPath.isNullOrBlank()) {
                        uploadedExerciseIds.add(exerciseId)
                        // Asociar también la ruta oficial del servidor al archivo local de la TV
                        TvLocalMediaCache.saveCapturedThumbnail(
                            exerciseId = exerciseId,
                            remoteImageUrl = savedServerPath,
                            jpegBytes = jpegBytes
                        )
                        withContext(Dispatchers.Main) {
                            capturedThumbnails[exerciseId] = savedServerPath
                        }
                        Log.i(TAG, "Captura TV guardada como imagen demostrativa del ejercicio #$exerciseId -> $savedServerPath")
                        return@withLock savedServerPath
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo subir captura al backend desde TV (#$exerciseId): ${e.message}")
                }
            }

            return@withLock capturedThumbnails[exerciseId]
                ?: TvLocalMediaCache.getCapturedThumbnailUri(exerciseId)
        }
    }

    private fun extractVideoFrameJpeg(videoUrl: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (videoUrl.startsWith("file://")) {
                retriever.setDataSource(videoUrl.removePrefix("file://"))
            } else {
                retriever.setDataSource(videoUrl, HashMap())
            }

            val rawBitmap = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null

            val scaled = scaleBitmapIfNeeded(rawBitmap, MAX_DIM_PX)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()
            baos.toByteArray()
        } catch (e: Exception) {
            Log.w(TAG, "Error extrayendo fotograma del video en TV ($videoUrl): ${e.message}")
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleBitmapIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, newW, newH, true)
    }
}
