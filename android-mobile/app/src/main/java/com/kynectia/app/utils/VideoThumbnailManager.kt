package com.kynectia.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.model.SaveExerciseThumbnailRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Extrae automáticamente una captura (fotograma) del video demostrativo cuando
 * un ejercicio no tiene imagen demostrativa, la guarda en disco local para mostrarla
 * de inmediato y la persiste en el backend como `demo_image_url` del ejercicio.
 */
object VideoThumbnailManager {
    private const val TAG = "VideoThumbnailManager"
    private const val THUMBS_DIR = "exercise_thumbs"
    private const val MAX_DIM_PX = 960

    /** Mapa reactivo Compose: exerciseId -> URL/URI de la captura disponible */
    val capturedThumbnails = mutableStateMapOf<Int, String>()

    private val perExerciseLocks = ConcurrentHashMap<Int, Mutex>()
    private val uploadedExerciseIds = ConcurrentHashMap.newKeySet<Int>()

    private fun getLocalThumbFile(context: Context, exerciseId: Int): File {
        val dir = File(context.applicationContext.filesDir, THUMBS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "ex_${exerciseId}.jpg")
    }

    /**
     * Devuelve la URL/URI efectiva a mostrar: la imagen oficial del ejercicio si existe,
     * o la captura ya generada desde su video.
     */
    fun resolveEffectiveImageUrl(
        context: Context,
        exerciseId: Int,
        demoImageUrl: String?
    ): String? {
        if (!demoImageUrl.isNullOrBlank()) {
            return ApiClient.resolveMediaUrl(context, demoImageUrl)
        }
        val cached = capturedThumbnails[exerciseId]
        if (!cached.isNullOrBlank()) {
            return if (cached.startsWith("file://")) cached else ApiClient.resolveMediaUrl(context, cached)
        }
        val localFile = getLocalThumbFile(context, exerciseId)
        if (localFile.exists() && localFile.length() > 512L) {
            return localFile.toURI().toString()
        }
        return null
    }

    /**
     * Si el ejercicio no tiene imagen demostrativa pero sí video asignado, captura un fotograma
     * del video, lo muestra inmediatamente en la UI y lo guarda en el servidor como `demo_image_url`.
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

        val lock = perExerciseLocks.computeIfAbsent(exerciseId) { Mutex() }
        lock.withLock {
            val existingRemote = capturedThumbnails[exerciseId]
            if (!existingRemote.isNullOrBlank() && uploadedExerciseIds.contains(exerciseId)) {
                return@withLock existingRemote
            }

            val appContext = context.applicationContext
            val localFile = getLocalThumbFile(appContext, exerciseId)
            var jpegBytes: ByteArray? = null

            if (localFile.exists() && localFile.length() > 512L) {
                jpegBytes = runCatching { localFile.readBytes() }.getOrNull()
                if (capturedThumbnails[exerciseId].isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        capturedThumbnails[exerciseId] = localFile.toURI().toString()
                    }
                }
            }

            if (jpegBytes == null) {
                val resolvedVideoUrl = ApiClient.resolveMediaUrl(appContext, demoVideoUrl)
                if (resolvedVideoUrl.isNullOrBlank()) return@withLock null

                jpegBytes = extractVideoFrameJpeg(resolvedVideoUrl)
                if (jpegBytes == null || jpegBytes.size < 512) {
                    return@withLock null
                }

                runCatching {
                    FileOutputStream(localFile).use { it.write(jpegBytes) }
                }

                val localUri = localFile.toURI().toString()
                withContext(Dispatchers.Main) {
                    capturedThumbnails[exerciseId] = localUri
                }
            }

            // Persistir la captura en el backend como demo_image_url oficial del ejercicio
            if (!uploadedExerciseIds.contains(exerciseId)) {
                try {
                    val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                    val response = ApiClient.getService(appContext).saveExerciseThumbnail(
                        id = exerciseId,
                        body = SaveExerciseThumbnailRequest(imageBase64 = "data:image/jpeg;base64,$base64")
                    )
                    val savedPath = response.data?.demoImageUrl
                    if (response.success && !savedPath.isNullOrBlank()) {
                        uploadedExerciseIds.add(exerciseId)
                        withContext(Dispatchers.Main) {
                            capturedThumbnails[exerciseId] = savedPath
                        }
                        Log.i(TAG, "Captura guardada como imagen demostrativa del ejercicio #$exerciseId -> $savedPath")
                        return@withLock savedPath
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo subir captura al backend para ejercicio #$exerciseId: ${e.message}")
                }
            }

            return@withLock capturedThumbnails[exerciseId] ?: localFile.toURI().toString()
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
            Log.w(TAG, "Error extrayendo fotograma del video ($videoUrl): ${e.message}")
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
