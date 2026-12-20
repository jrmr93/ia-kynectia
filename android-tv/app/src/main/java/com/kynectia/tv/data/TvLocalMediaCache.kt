package com.kynectia.tv.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Gestor de almacenamiento local persistente de videos e imágenes en Android TV.
 * Descarga los archivos multimedia cuando la TV está vinculada y los sirve desde
 * `file://` para que el Modo Local funcione 100% sin conexión al teléfono ni al servidor.
 */
object TvLocalMediaCache {
    private const val TAG = "TvLocalMediaCache"
    private const val MEDIA_DIR_NAME = "kynectia_offline_media"
    private const val MIN_FREE_SPACE_BYTES = 60L * 1024L * 1024L // Conservar al menos 60 MB libres en TV
    private const val MAX_SINGLE_FILE_BYTES = 50L * 1024L * 1024L // Máximo 50 MB por archivo

    @Volatile
    private var mediaDir: File? = null

    private val syncMutex = Mutex()

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun init(context: Context) {
        if (mediaDir == null) {
            synchronized(this) {
                if (mediaDir == null) {
                    val dir = File(context.applicationContext.filesDir, MEDIA_DIR_NAME)
                    if (!dir.exists()) {
                        dir.mkdirs()
                    }
                    mediaDir = dir
                }
            }
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun extractExtension(url: String, isVideoHint: Boolean = false): String {
        val cleanPath = url.substringBefore("?").substringBefore("#")
        val lastDot = cleanPath.lastIndexOf('.')
        if (lastDot > cleanPath.lastIndexOf('/')) {
            val ext = cleanPath.substring(lastDot + 1).lowercase()
            if (ext in setOf("mp4", "webm", "mkv", "mov", "m4v", "jpg", "jpeg", "png", "webp", "gif")) {
                return ext
            }
        }
        return if (isVideoHint) "mp4" else "jpg"
    }

    private fun fileForRemoteUrl(remoteUrl: String, isVideoHint: Boolean = false): File? {
        val dir = mediaDir ?: return null
        if (!dir.exists()) dir.mkdirs()
        val ext = extractExtension(remoteUrl, isVideoHint)
        return File(dir, "${sha256(remoteUrl)}.$ext")
    }

    /**
     * Devuelve la URI `file://...` si el video o imagen ya está descargado en la TV.
     */
    fun getLocalUri(urlOrPath: String?): String? {
        if (urlOrPath.isNullOrBlank()) return null
        if (urlOrPath.startsWith("file://")) {
            val f = File(urlOrPath.removePrefix("file://"))
            return if (f.exists() && f.length() > 0L) urlOrPath else null
        }
        val remoteUrl = TvApiClient.resolveRemoteMediaUrl(urlOrPath) ?: return null
        val dir = mediaDir ?: return null
        val hash = sha256(remoteUrl)
        // Buscar primero con la extensión esperada; si no, verificar variantes (ej. imágenes Unsplash sin extensión)
        val primary = fileForRemoteUrl(remoteUrl)
        if (primary != null && primary.exists() && primary.length() > 0L) {
            return primary.toURI().toString()
        }
        val altVideo = File(dir, "$hash.mp4")
        if (altVideo.exists() && altVideo.length() > 0L) {
            return altVideo.toURI().toString()
        }
        return null
    }

    /**
     * Descarga y almacena en disco todos los videos e imágenes de las rutinas y ejercicios
     * recibidos tras una vinculación, eliminando archivos obsoletos de vinculaciones anteriores.
     */
    suspend fun syncAllMedia(
        routines: List<WorkoutRoutine>,
        exercises: List<Exercise>
    ) = withContext(Dispatchers.IO) {
        val dir = mediaDir ?: return@withContext
        syncMutex.withLock {
            val mediaItems = LinkedHashMap<String, Boolean>() // remoteUrl -> isVideo

            fun register(raw: String?, isVideo: Boolean) {
                val resolved = TvApiClient.resolveRemoteMediaUrl(raw) ?: return
                if (!mediaItems.containsKey(resolved) || isVideo) {
                    mediaItems[resolved] = isVideo
                }
            }

            routines.forEach { routine ->
                register(routine.cover_image_url, isVideo = false)
                routine.exercises.forEach { ex ->
                    register(ex.demo_video_url, isVideo = true)
                    register(ex.demo_image_url, isVideo = false)
                }
            }
            exercises.forEach { ex ->
                register(ex.demo_video_url, isVideo = true)
                register(ex.demo_image_url, isVideo = false)
            }

            val expectedFileNames = mutableSetOf<String>()
            var downloadedCount = 0
            var alreadyCachedCount = 0

            for ((remoteUrl, isVideo) in mediaItems) {
                val targetFile = fileForRemoteUrl(remoteUrl, isVideo) ?: continue
                expectedFileNames.add(targetFile.name)

                if (targetFile.exists() && targetFile.length() > 0L) {
                    alreadyCachedCount++
                    continue
                }

                // Verificar espacio libre disponible antes de descargar
                if (dir.usableSpace < MIN_FREE_SPACE_BYTES) {
                    Log.w(TAG, "Espacio libre limitado en TV (${dir.usableSpace / (1024 * 1024)} MB). Omitiendo descarga de $remoteUrl")
                    continue
                }

                if (downloadFile(remoteUrl, targetFile)) {
                    downloadedCount++
                }
            }

            // Limpiar archivos multimedia antiguos que ya no pertenecen al catálogo sincronizado
            // (conservar las capturas locales generadas `thumb_ex_*.jpg`)
            if (mediaItems.isNotEmpty()) {
                val files = dir.listFiles() ?: emptyArray()
                var prunedCount = 0
                for (f in files) {
                    if (f.isFile && !f.name.startsWith("thumb_ex_") && f.name !in expectedFileNames) {
                        if (f.delete()) prunedCount++
                    }
                }
                Log.i(
                    TAG,
                    "Sincronización multimedia local completada: $downloadedCount descargados, $alreadyCachedCount ya almacenados, $prunedCount obsoletos eliminados."
                )
            }
        }
    }

    private fun downloadFile(remoteUrl: String, targetFile: File): Boolean {
        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        return try {
            val request = Request.Builder().url(remoteUrl).build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "HTTP ${response.code} al descargar media offline: $remoteUrl")
                    return false
                }
                val body = response.body ?: return false
                val contentLength = body.contentLength()
                if (contentLength > MAX_SINGLE_FILE_BYTES) {
                    Log.w(TAG, "Archivo demasiado grande (${contentLength / (1024 * 1024)} MB), omitido: $remoteUrl")
                    return false
                }

                var totalWritten = 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalWritten += read
                            if (totalWritten > MAX_SINGLE_FILE_BYTES) {
                                partFile.delete()
                                return false
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }

                if (totalWritten > 0L) {
                    if (targetFile.exists()) targetFile.delete()
                    val renamed = partFile.renameTo(targetFile)
                    if (!renamed) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    Log.d(TAG, "Media guardada localmente (${totalWritten / 1024} KB): ${targetFile.name}")
                    true
                } else {
                    partFile.delete()
                    false
                }
            }
        } catch (e: Exception) {
            partFile.delete()
            Log.w(TAG, "No se pudo descargar media offline ($remoteUrl): ${e.message}")
            false
        }
    }

    fun getLocalMediaCount(): Int {
        val dir = mediaDir ?: return 0
        return dir.listFiles()?.count { it.isFile && !it.name.endsWith(".part") && it.length() > 0L } ?: 0
    }

    /**
     * Guarda localmente la captura de fotograma de video para un ejercicio (para Modo Local y caché rápida).
     * Si también se proporciona `remoteImageUrl` (p. ej. `/uploads/images/exercise-thumb-19.jpg`),
     * lo guarda bajo su hash para que `resolveMediaUrl` lo resuelva desde disco al instante.
     */
    fun saveCapturedThumbnail(
        exerciseId: Int,
        remoteImageUrl: String?,
        jpegBytes: ByteArray
    ): String? {
        val dir = mediaDir ?: return null
        if (!dir.exists()) dir.mkdirs()
        return try {
            val thumbFile = File(dir, "thumb_ex_${exerciseId}.jpg")
            FileOutputStream(thumbFile).use { it.write(jpegBytes) }

            if (!remoteImageUrl.isNullOrBlank()) {
                val resolved = TvApiClient.resolveRemoteMediaUrl(remoteImageUrl)
                if (!resolved.isNullOrBlank()) {
                    val hashedFile = fileForRemoteUrl(resolved, isVideoHint = false)
                    if (hashedFile != null) {
                        FileOutputStream(hashedFile).use { it.write(jpegBytes) }
                    }
                }
            }
            thumbFile.toURI().toString()
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar captura local para ejercicio #$exerciseId: ${e.message}")
            null
        }
    }

    fun getCapturedThumbnailUri(exerciseId: Int): String? {
        val dir = mediaDir ?: return null
        val thumbFile = File(dir, "thumb_ex_${exerciseId}.jpg")
        return if (thumbFile.exists() && thumbFile.length() > 512L) {
            thumbFile.toURI().toString()
        } else {
            null
        }
    }

    fun readCapturedThumbnailBytes(exerciseId: Int): ByteArray? {
        val dir = mediaDir ?: return null
        val thumbFile = File(dir, "thumb_ex_${exerciseId}.jpg")
        if (!thumbFile.exists() || thumbFile.length() <= 512L) return null
        return runCatching { thumbFile.readBytes() }.getOrNull()
    }
}
