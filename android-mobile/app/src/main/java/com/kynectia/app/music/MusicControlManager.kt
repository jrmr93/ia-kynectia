package com.kynectia.app.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.model.SpotifyControlRequest
import com.kynectia.app.data.model.SpotifyDeviceItem
import com.kynectia.app.data.model.SpotifyNowPlayingData
import com.kynectia.app.data.model.SpotifyTransferRequest
import com.kynectia.app.data.model.TvMediaNowPlayingPayload
import com.kynectia.app.data.tv.TvCastManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

enum class MusicControlTarget(val label: String) {
    AUTO("Auto"),
    MOBILE("Celular"),
    TV("TV"),
    SPOTIFY_API("API Spotify")
}

data class MusicAppOption(
    val id: String,
    val displayName: String,
    val packageName: String,
    val webFallbackUrl: String,
    val isInstalled: Boolean
)

data class MusicPlaybackState(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val sourceAppName: String? = null,
    val sourcePackageName: String? = null,
    val artwork: Bitmap? = null,
    val artworkUrl: String? = null,
    val activeOrigin: String = "mobile", // "mobile" o "tv"
    val hasNotificationAccess: Boolean = false,
    val manualTargetTv: Boolean? = null, // mantenido por compatibilidad
    val isSpotifyConnectActive: Boolean = false,
    val isSpotifyApiConnected: Boolean = false,
    val spotifyDeviceName: String? = null
)

/**
 * Controlador universal de música para Kynectia Mobile con sincronización bidireccional
 * de título, artista y carátula entre el Celular y la Pantalla Android TV.
 */
object MusicControlManager {
    private val _state = MutableStateFlow(MusicPlaybackState())
    val state: StateFlow<MusicPlaybackState> = _state.asStateFlow()

    private val _controlTarget = MutableStateFlow(MusicControlTarget.AUTO)
    val controlTarget: StateFlow<MusicControlTarget> = _controlTarget.asStateFlow()

    private val _spotifyDevices = MutableStateFlow<List<SpotifyDeviceItem>>(emptyList())
    val spotifyDevices: StateFlow<List<SpotifyDeviceItem>> = _spotifyDevices.asStateFlow()

    private val _isLoadingSpotifyDevices = MutableStateFlow(false)
    val isLoadingSpotifyDevices: StateFlow<Boolean> = _isLoadingSpotifyDevices.asStateFlow()

    private val _spotifyStatusMessage = MutableStateFlow<String?>(null)
    val spotifyStatusMessage: StateFlow<String?> = _spotifyStatusMessage.asStateFlow()

    private const val PREFS_NAME = "kynectia_mobile_music_prefs"
    private const val KEY_AUTO_RESUME_ENABLED = "mobile_music_auto_resume_enabled"
    private const val KEY_LAST_TARGET = "mobile_music_last_target"
    private const val KEY_LAST_SPOTIFY_DEVICE_ID = "mobile_music_last_spotify_device_id"
    private const val KEY_LAST_SPOTIFY_DEVICE_NAME = "mobile_music_last_spotify_device_name"
    private const val KEY_LAST_WAS_PLAYING = "mobile_music_last_was_playing"

    @Volatile
    private var musicPrefs: SharedPreferences? = null
    @Volatile
    private var hasAttemptedStartupAutoResume: Boolean = false
    @Volatile
    private var wasBackgroundedOrScreenOff: Boolean = false
    @Volatile
    private var lastAutoResumeTriggeredMs: Long = 0L

    private val _autoResumeEnabled = MutableStateFlow(true)
    val autoResumeEnabled: StateFlow<Boolean> = _autoResumeEnabled.asStateFlow()

    private val _lastSavedPlaybackSummary = MutableStateFlow<String?>(null)
    val lastSavedPlaybackSummary: StateFlow<String?> = _lastSavedPlaybackSummary.asStateFlow()

    private fun ensurePrefs(context: Context): SharedPreferences {
        return musicPrefs ?: synchronized(this) {
            musicPrefs ?: context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .also { p ->
                    musicPrefs = p
                    _autoResumeEnabled.value = p.getBoolean(KEY_AUTO_RESUME_ENABLED, true)
                    updateSavedSummaryFromPrefs(p)
                }
        }
    }

    private fun updateSavedSummaryFromPrefs(p: SharedPreferences) {
        val targetName = p.getString(KEY_LAST_TARGET, null)
        val devName = p.getString(KEY_LAST_SPOTIFY_DEVICE_NAME, null)
        val target = MusicControlTarget.entries.find { it.name == targetName }
        _lastSavedPlaybackSummary.value = when (target) {
            MusicControlTarget.SPOTIFY_API -> if (!devName.isNullOrBlank()) "API Spotify · $devName" else "API Spotify"
            MusicControlTarget.MOBILE -> "Audio local en este celular"
            MusicControlTarget.TV -> "Pantalla Android TV"
            else -> if (!devName.isNullOrBlank()) "API Spotify · $devName" else null
        }
    }

    fun setAutoResumeEnabled(context: Context, enabled: Boolean) {
        val p = ensurePrefs(context)
        p.edit().putBoolean(KEY_AUTO_RESUME_ENABLED, enabled).apply()
        _autoResumeEnabled.value = enabled
        updateSavedSummaryFromPrefs(p)
    }

    private fun persistPlaybackSnapshot(
        target: MusicControlTarget? = null,
        spotifyDeviceId: String? = null,
        spotifyDeviceName: String? = null,
        wasPlaying: Boolean? = null
    ) {
        val p = musicPrefs ?: return
        val editor = p.edit()
        if (target != null) editor.putString(KEY_LAST_TARGET, target.name)
        if (!spotifyDeviceId.isNullOrBlank()) editor.putString(KEY_LAST_SPOTIFY_DEVICE_ID, spotifyDeviceId)
        if (!spotifyDeviceName.isNullOrBlank()) editor.putString(KEY_LAST_SPOTIFY_DEVICE_NAME, spotifyDeviceName)
        if (wasPlaying != null) editor.putBoolean(KEY_LAST_WAS_PLAYING, wasPlaying)
        editor.apply()
        updateSavedSummaryFromPrefs(p)
    }

    /**
     * Inicializa las preferencias musicales y, si la opción de recordar/reanudar está activada,
     * restaura el último modo y dispositivo utilizado (p. ej. API Spotify + parlante activo)
     * reanudando automáticamente la reproducción al abrir la app.
     */
    fun initAndAutoResumeIfEnabled(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        if (hasAttemptedStartupAutoResume) return
        hasAttemptedStartupAutoResume = true
        triggerAutoResumeIfEnabled(appCtx, forceResumeEvenIfPaused = true, delayMs = 1300L)
    }

    fun onAppBackgrounded() {
        wasBackgroundedOrScreenOff = true
    }

    fun onScreenTurnedOff() {
        wasBackgroundedOrScreenOff = true
    }

    fun onScreenTurnedOn(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        if (!wasBackgroundedOrScreenOff) return
        wasBackgroundedOrScreenOff = false
        triggerAutoResumeIfEnabled(appCtx, forceResumeEvenIfPaused = true, delayMs = 1100L)
    }

    fun onAppForegrounded(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        if (!wasBackgroundedOrScreenOff) return
        wasBackgroundedOrScreenOff = false
        triggerAutoResumeIfEnabled(appCtx, forceResumeEvenIfPaused = true, delayMs = 850L)
    }

    private fun triggerAutoResumeIfEnabled(
        context: Context,
        forceResumeEvenIfPaused: Boolean,
        delayMs: Long
    ) {
        val appCtx = context.applicationContext
        val p = ensurePrefs(appCtx)
        if (!p.getBoolean(KEY_AUTO_RESUME_ENABLED, true)) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastAutoResumeTriggeredMs < 4_000L) return
        lastAutoResumeTriggeredMs = now

        val savedTargetName = p.getString(KEY_LAST_TARGET, null)
        val savedTarget = MusicControlTarget.entries.find { it.name == savedTargetName }
        val savedDeviceId = p.getString(KEY_LAST_SPOTIFY_DEVICE_ID, null)
        val savedDeviceName = p.getString(KEY_LAST_SPOTIFY_DEVICE_NAME, null)
        val wasPlaying = p.getBoolean(KEY_LAST_WAS_PLAYING, false)
        val shouldStartPlayback = forceResumeEvenIfPaused || wasPlaying

        if (savedTarget != null) {
            _controlTarget.value = savedTarget
        }

        val shouldResumeSpotifyApi = savedTarget == MusicControlTarget.SPOTIFY_API ||
            (!savedDeviceId.isNullOrBlank() && (savedTarget == null || savedTarget == MusicControlTarget.AUTO))

        scope.launch {
            delay(delayMs)
            if (!_autoResumeEnabled.value) return@launch
            if (shouldResumeSpotifyApi) {
                _controlTarget.value = MusicControlTarget.SPOTIFY_API
                val uid = resolveUserId(appCtx)
                try {
                    val nowRes = ApiClient.getService(appCtx).getSpotifyNowPlaying(userId = uid)
                    val sp = nowRes.data
                    if (sp != null) {
                        spotifyConnectState = sp
                    }
                    if (sp?.connected == true) {
                        val alreadyPlaying = sp.isPlaying
                        var targetDeviceId = savedDeviceId?.takeIf { it.isNotBlank() } ?: sp.deviceId
                        if (!alreadyPlaying && shouldStartPlayback) {
                            var resumed = false
                            if (!targetDeviceId.isNullOrBlank()) {
                                try {
                                    val transferRes = ApiClient.getService(appCtx).transferSpotifyPlayback(
                                        SpotifyTransferRequest(userId = uid, deviceId = targetDeviceId)
                                    )
                                    resumed = transferRes.success && transferRes.data?.transferred == true
                                } catch (_: Exception) {}
                            }
                            if (!resumed) {
                                try {
                                    val playRes = ApiClient.getService(appCtx).controlSpotifyPlayback(
                                        SpotifyControlRequest(
                                            userId = uid,
                                            action = "PLAY",
                                            deviceId = targetDeviceId
                                        )
                                    )
                                    resumed = playRes.success && playRes.data?.ok == true
                                } catch (_: Exception) {}
                            }
                            if (!resumed) {
                                try {
                                    val devRes = ApiClient.getService(appCtx).getSpotifyDevices(userId = uid)
                                    val firstAvail = devRes.data?.devices?.firstOrNull { !it.isRestricted }
                                    if (firstAvail != null && firstAvail.id.isNotBlank()) {
                                        targetDeviceId = firstAvail.id
                                        ApiClient.getService(appCtx).transferSpotifyPlayback(
                                            SpotifyTransferRequest(userId = uid, deviceId = firstAvail.id)
                                        )
                                    }
                                } catch (_: Exception) {}
                            }
                            if (!savedDeviceName.isNullOrBlank()) {
                                _spotifyStatusMessage.value = "Reanudando en $savedDeviceName..."
                            }
                            delay(700)
                        }
                        pollSpotifyConnectIfNeeded(appCtx, force = true, preferFast = true)
                        delay(300)
                        refreshState(appCtx, publishToRemote = TvCastManager.isTvConnected.value)
                        refreshSpotifyDevices(appCtx)
                    }
                } catch (_: Exception) {}
            } else if (savedTarget == MusicControlTarget.MOBILE && shouldStartPlayback) {
                try {
                    if (BluetoothAudioManager.hasPermissions(appCtx)) {
                        BluetoothAudioManager.forceConnectDefault(appCtx)
                    }
                } catch (_: Exception) {}
                refreshState(appCtx, publishToRemote = false)
                if (!_state.value.isPlaying) {
                    dispatchMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY)
                    delay(500)
                    refreshState(appCtx, publishToRemote = TvCastManager.isTvConnected.value)
                }
            } else if (savedTarget == MusicControlTarget.TV && shouldStartPlayback && TvCastManager.isTvConnected.value) {
                refreshState(appCtx, publishToRemote = false)
                if (!_state.value.isPlaying) {
                    TvCastManager.sendTvMediaControl(appCtx, "PLAY_PAUSE")
                }
            } else if (shouldStartPlayback) {
                // Fallback en modo AUTO: si Spotify API está conectado en el servidor, reanudar automáticamente
                val uid = resolveUserId(appCtx)
                try {
                    val nowRes = ApiClient.getService(appCtx).getSpotifyNowPlaying(userId = uid)
                    val sp = nowRes.data
                    if (sp?.connected == true && !sp.isPlaying) {
                        val targetId = savedDeviceId?.takeIf { it.isNotBlank() } ?: sp.deviceId
                        if (!targetId.isNullOrBlank()) {
                            ApiClient.getService(appCtx).transferSpotifyPlayback(
                                SpotifyTransferRequest(userId = uid, deviceId = targetId)
                            )
                        } else {
                            ApiClient.getService(appCtx).controlSpotifyPlayback(
                                SpotifyControlRequest(userId = uid, action = "PLAY")
                            )
                        }
                        delay(600)
                        pollSpotifyConnectIfNeeded(appCtx, force = true, preferFast = true)
                        refreshState(appCtx, publishToRemote = TvCastManager.isTvConnected.value)
                    } else if (sp?.connected != true) {
                        refreshState(appCtx, publishToRemote = false)
                        if (!_state.value.isPlaying && !_state.value.title.isNullOrBlank()) {
                            dispatchMediaKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var spotifyConnectState: SpotifyNowPlayingData? = null
    @Volatile
    private var lastSpotifyPollMs: Long = 0L
    @Volatile
    private var spotifyPollInFlight: Boolean = false

    @Volatile
    private var remoteMediaState: TvMediaNowPlayingPayload? = null
    @Volatile
    private var cachedRemoteBase64Hash: Int = 0
    @Volatile
    private var cachedRemoteBitmap: Bitmap? = null

    @Volatile
    private var lastPublishedSignature: String = ""
    @Volatile
    private var lastPublishedAtMs: Long = 0L

    private val knownApps = listOf(
        Triple("spotify", "Spotify", "com.spotify.music" to "https://open.spotify.com"),
        Triple("apple_music", "Apple Music", "com.apple.android.music" to "https://music.apple.com"),
        Triple("yt_music", "YouTube Music", "com.google.android.apps.youtube.music" to "https://music.youtube.com"),
        Triple("amazon_music", "Amazon Music", "com.amazon.mp3" to "https://music.amazon.com"),
        Triple("deezer", "Deezer", "deezer.android.app" to "https://www.deezer.com"),
        Triple("tidal", "TIDAL", "com.aspiro.tidal" to "https://listen.tidal.com")
    )

    fun setControlTarget(context: Context, target: MusicControlTarget) {
        ensurePrefs(context)
        _controlTarget.value = target
        persistPlaybackSnapshot(target = target)
        _state.value = _state.value.copy(
            manualTargetTv = when (target) {
                MusicControlTarget.TV -> true
                MusicControlTarget.MOBILE -> false
                else -> null
            }
        )
        if (target == MusicControlTarget.SPOTIFY_API) {
            pollSpotifyConnectIfNeeded(context, force = true, preferFast = true)
            refreshSpotifyDevices(context)
        }
    }

    fun setControlTvTarget(targetTv: Boolean?) {
        _controlTarget.value = when (targetTv) {
            true -> MusicControlTarget.TV
            false -> MusicControlTarget.MOBILE
            null -> MusicControlTarget.AUTO
        }
        _state.value = _state.value.copy(manualTargetTv = targetTv)
    }

    fun clearSpotifyStatusMessage() {
        _spotifyStatusMessage.value = null
    }

    private fun resolveUserId(context: Context): Int {
        return SessionManager.getInstance(context.applicationContext).getUserProfile().id.takeIf { it > 0 } ?: 1
    }

    private fun pollSpotifyConnectIfNeeded(context: Context, force: Boolean = false, preferFast: Boolean = false) {
        if (spotifyPollInFlight) return
        val now = System.currentTimeMillis()
        val prev = spotifyConnectState
        val intervalMs = when {
            force -> 0L
            prev == null -> 4_000L
            !prev.connected -> 15_000L
            preferFast -> 3_000L
            else -> 12_000L
        }
        if (now - lastSpotifyPollMs < intervalMs) return
        lastSpotifyPollMs = now
        spotifyPollInFlight = true
        val appCtx = context.applicationContext
        val uid = resolveUserId(appCtx)
        scope.launch {
            try {
                val res = ApiClient.getService(appCtx).getSpotifyNowPlaying(userId = uid)
                if (res.success && res.data != null) {
                    spotifyConnectState = res.data
                }
            } catch (_: Exception) {
            } finally {
                spotifyPollInFlight = false
            }
        }
    }

    fun refreshSpotifyDevices(context: Context) {
        val appCtx = context.applicationContext
        val uid = resolveUserId(appCtx)
        _isLoadingSpotifyDevices.value = true
        scope.launch {
            try {
                val res = ApiClient.getService(appCtx).getSpotifyDevices(userId = uid)
                if (res.success && res.data != null) {
                    _spotifyDevices.value = res.data.devices
                }
            } catch (_: Exception) {
            } finally {
                _isLoadingSpotifyDevices.value = false
            }
        }
    }

    fun transferSpotifyDevice(context: Context, device: SpotifyDeviceItem) {
        if (device.id.isBlank()) return
        val appCtx = context.applicationContext
        val uid = resolveUserId(appCtx)
        _spotifyStatusMessage.value = "Cambiando a ${device.name}..."
        scope.launch {
            try {
                val res = ApiClient.getService(appCtx).transferSpotifyPlayback(
                    SpotifyTransferRequest(userId = uid, deviceId = device.id)
                )
                if (res.success && res.data?.transferred == true) {
                    _spotifyDevices.value = _spotifyDevices.value.map {
                        it.copy(isActive = it.id == device.id)
                    }
                    _spotifyStatusMessage.value = "Reproduciendo en ${device.name}"
                    _controlTarget.value = MusicControlTarget.SPOTIFY_API
                    persistPlaybackSnapshot(
                        target = MusicControlTarget.SPOTIFY_API,
                        spotifyDeviceId = device.id,
                        spotifyDeviceName = device.name,
                        wasPlaying = true
                    )
                    delay(650)
                    pollSpotifyConnectIfNeeded(appCtx, force = true, preferFast = true)
                    delay(350)
                    refreshState(appCtx, publishToRemote = TvCastManager.isTvConnected.value)
                    refreshSpotifyDevices(appCtx)
                } else {
                    _spotifyStatusMessage.value = res.message ?: "No se pudo cambiar a ${device.name}"
                }
            } catch (e: Exception) {
                _spotifyStatusMessage.value = "Error cambiando parlante: ${e.localizedMessage ?: "sin conexión"}"
            }
        }
    }

    fun isControllingTvNow(): Boolean {
        if (_controlTarget.value == MusicControlTarget.SPOTIFY_API) return false
        if (_state.value.isSpotifyConnectActive && _controlTarget.value == MusicControlTarget.AUTO) return false
        if (!TvCastManager.isTvConnected.value) return false
        val s = _state.value
        return when (_controlTarget.value) {
            MusicControlTarget.TV -> true
            MusicControlTarget.MOBILE -> false
            MusicControlTarget.SPOTIFY_API -> false
            MusicControlTarget.AUTO -> s.activeOrigin == "tv"
        }
    }

    fun hasNotificationListenerPermission(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val expected = ComponentName(context, KynectiaMusicListenerService::class.java).flattenToString()
            flat.contains(expected) || flat.contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    private fun getActiveController(context: Context): MediaController? {
        if (!hasNotificationListenerPermission(context)) return null
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return null
            val component = ComponentName(context, KynectiaMusicListenerService::class.java)
            val controllers = msm.getActiveSessions(component)
                .filter { it.packageName != context.packageName }
            controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun friendlyAppName(packageName: String?): String? {
        if (packageName.isNullOrBlank()) return null
        knownApps.find { it.third.first == packageName }?.let { return it.second }
        return when {
            packageName.contains("spotify", ignoreCase = true) -> "Spotify"
            packageName.contains("apple", ignoreCase = true) -> "Apple Music"
            packageName.contains("youtube", ignoreCase = true) -> "YouTube Music"
            packageName.contains("amazon", ignoreCase = true) -> "Amazon Music"
            packageName.contains("deezer", ignoreCase = true) -> "Deezer"
            packageName.contains("soundcloud", ignoreCase = true) -> "SoundCloud"
            else -> "Reproductor"
        }
    }

    private fun encodeArtworkToBase64(bitmap: Bitmap?): String? {
        if (bitmap == null) return null
        return try {
            val maxDim = 160
            val w = bitmap.width
            val h = bitmap.height
            val scaled = if (w > maxDim || h > maxDim) {
                val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
                Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
            } else bitmap
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 76, baos)
            if (scaled !== bitmap) scaled.recycle()
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadLocalUriBitmap(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) return null
        return try {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeArtworkBase64(b64: String?): Bitmap? {
        if (b64.isNullOrBlank()) return null
        val hash = b64.hashCode()
        if (hash == cachedRemoteBase64Hash && cachedRemoteBitmap != null) {
            return cachedRemoteBitmap
        }
        return try {
            val clean = b64.substringAfter("base64,", b64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            cachedRemoteBase64Hash = hash
            cachedRemoteBitmap = bmp
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun applyRemoteMediaState(remote: TvMediaNowPlayingPayload) {
        remoteMediaState = remote
        val cur = _state.value

        // Cuando API Spotify está activa o seleccionada, jamás sobrescribir con el eco de mediaState
        if (cur.isSpotifyConnectActive || _controlTarget.value == MusicControlTarget.SPOTIFY_API) {
            return
        }

        val hasPayload = remote.isPlaying || !remote.title.isNullOrBlank()
        if (remote.origin == "tv") {
            val localPlaying = cur.activeOrigin == "mobile" && cur.isPlaying
            if (!localPlaying && (remote.isPlaying || cur.title.isNullOrBlank())) {
                _state.value = cur.copy(
                    isPlaying = remote.isPlaying,
                    title = remote.title,
                    artist = remote.artist,
                    sourceAppName = remote.sourceAppName ?: "Android TV",
                    artwork = decodeArtworkBase64(remote.artworkBase64),
                    artworkUrl = remote.artworkUrl,
                    activeOrigin = "tv"
                )
            }
        } else if (remote.origin == "mobile" && hasPayload) {
            if (!cur.title.isNullOrBlank() && remote.title.equals(cur.title, ignoreCase = true)) {
                if (cur.artwork == null && cur.artworkUrl.isNullOrBlank() && !remote.artworkUrl.isNullOrBlank()) {
                    _state.value = cur.copy(artworkUrl = remote.artworkUrl)
                }
            } else if (cur.title.isNullOrBlank()) {
                _state.value = cur.copy(
                    isPlaying = remote.isPlaying,
                    title = remote.title,
                    artist = remote.artist,
                    sourceAppName = remote.sourceAppName ?: "Celular",
                    artwork = decodeArtworkBase64(remote.artworkBase64),
                    artworkUrl = remote.artworkUrl,
                    activeOrigin = "mobile"
                )
            }
        } else if (!hasPayload && cur.activeOrigin == remote.origin) {
            _state.value = cur.copy(
                isPlaying = false,
                title = null,
                artist = null,
                sourceAppName = null,
                artwork = null,
                artworkUrl = null
            )
        }
    }

    fun refreshState(context: Context, publishToRemote: Boolean = false) {
        val appCtx = context.applicationContext
        val hasAccess = hasNotificationListenerPermission(appCtx)
        val controller = getActiveController(appCtx)

        var localPlaying = false
        var localTitle: String? = null
        var localArtist: String? = null
        var localApp: String? = null
        var localPkg: String? = null
        var localArtwork: Bitmap? = null
        var localArtUri: String? = null

        if (controller != null) {
            val meta = controller.metadata
            val pbState = controller.playbackState
            localPkg = controller.packageName
            localTitle = (meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))?.takeIf { it.isNotBlank() }
            localArtist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))?.takeIf { it.isNotBlank() }
            val rawArtUri = listOf(
                meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                meta?.getString(MediaMetadata.METADATA_KEY_ART_URI),
                meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            ).firstOrNull { !it.isNullOrBlank() }
            localArtUri = rawArtUri?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            localArtwork = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                ?: loadLocalUriBitmap(appCtx, rawArtUri)
            localApp = friendlyAppName(controller.packageName)
            localPlaying = pbState?.state == PlaybackState.STATE_PLAYING
        }

        val localIsRemoteCast = controller != null && (
            controller.playbackInfo.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE ||
                controller.playbackState?.state == PlaybackState.STATE_NONE
        )
        val hasLocalRealTrack = controller != null && (localPlaying || !localTitle.isNullOrBlank())
        val hasActiveLocalPlayback = hasLocalRealTrack && !localIsRemoteCast

        // Consultar Spotify Connect en segundo plano para soportar control de cualquier parlante (Echo, TV, PC, etc.)
        val forceSpotifyApi = _controlTarget.value == MusicControlTarget.SPOTIFY_API
        val forceMobile = _controlTarget.value == MusicControlTarget.MOBILE
        val forceTv = _controlTarget.value == MusicControlTarget.TV

        pollSpotifyConnectIfNeeded(
            appCtx,
            force = false,
            preferFast = forceSpotifyApi || localIsRemoteCast || !hasActiveLocalPlayback
        )

        val sp = spotifyConnectState
        val spotifyConnected = sp?.connected == true
        val useSpotifyConnect = !forceMobile && !forceTv && spotifyConnected && (
            (forceSpotifyApi && (sp.isActive || !sp.title.isNullOrBlank())) ||
                (sp.isActive && !sp.title.isNullOrBlank() && (!hasActiveLocalPlayback || localIsRemoteCast))
        )

        if (useSpotifyConnect && sp != null) {
            ensurePrefs(appCtx)
            val deviceSuffix = sp.deviceName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
            _state.value = _state.value.copy(
                isPlaying = sp.isPlaying,
                title = sp.title,
                artist = sp.artist,
                sourceAppName = "Spotify$deviceSuffix",
                sourcePackageName = "com.spotify.music",
                artwork = null,
                artworkUrl = sp.artworkUrl,
                activeOrigin = "mobile",
                hasNotificationAccess = hasAccess,
                isSpotifyConnectActive = true,
                isSpotifyApiConnected = true,
                spotifyDeviceName = sp.deviceName
            )
            persistPlaybackSnapshot(
                target = if (_controlTarget.value == MusicControlTarget.AUTO || _controlTarget.value == MusicControlTarget.SPOTIFY_API) {
                    MusicControlTarget.SPOTIFY_API
                } else _controlTarget.value,
                spotifyDeviceId = sp.deviceId,
                spotifyDeviceName = sp.deviceName,
                wasPlaying = sp.isPlaying
            )
            return
        }

        // Publicar estado local hacia el backend/TV SOLO si hay una pista musical real (nunca videos de ejercicio)
        if (publishToRemote && hasActiveLocalPlayback && !localTitle.isNullOrBlank() && TvCastManager.isTvConnected.value) {
            val sig = "$localPlaying|$localTitle|$localArtist|$localApp|${localArtwork != null}|$localArtUri"
            val now = System.currentTimeMillis()
            val shouldPublish = sig != lastPublishedSignature || (localPlaying && now - lastPublishedAtMs > 10_000L)
            if (shouldPublish) {
                lastPublishedSignature = sig
                lastPublishedAtMs = now
                TvCastManager.publishMediaState(
                    appCtx,
                    TvMediaNowPlayingPayload(
                        origin = "mobile",
                        isPlaying = localPlaying,
                        title = localTitle,
                        artist = localArtist,
                        sourceAppName = localApp ?: "Celular",
                        artworkBase64 = encodeArtworkToBase64(localArtwork),
                        artworkUrl = localArtUri,
                        updatedAt = now
                    )
                )
            }
        }

        // Mezclar estado local vs estado sincronizado desde el servidor/TV (evitando estados obsoletos al pausar)
        val remote = remoteMediaState
        val remoteHasTrack = remote != null && (remote.isPlaying || !remote.title.isNullOrBlank())
        val useRemote = remote != null && remoteHasTrack && !(hasLocalRealTrack && localPlaying) && (
            (remote.origin == "tv" && (remote.isPlaying || !hasLocalRealTrack)) ||
            (remote.origin == "mobile" && !hasLocalRealTrack && remote.isPlaying)
        )

        if (useRemote) {
            _state.value = _state.value.copy(
                isPlaying = remote.isPlaying,
                title = remote.title,
                artist = remote.artist,
                sourceAppName = remote.sourceAppName ?: if (remote.origin == "tv") "Android TV" else "Celular",
                artwork = decodeArtworkBase64(remote.artworkBase64),
                artworkUrl = remote.artworkUrl,
                activeOrigin = remote.origin,
                hasNotificationAccess = hasAccess,
                isSpotifyConnectActive = forceSpotifyApi && spotifyConnected,
                isSpotifyApiConnected = spotifyConnected,
                spotifyDeviceName = sp?.deviceName
            )
        } else {
            val serverEnrichedArtUrl = remoteMediaState
                ?.takeIf { it.origin == "mobile" && it.title == localTitle }
                ?.artworkUrl
            _state.value = _state.value.copy(
                isPlaying = localPlaying,
                title = localTitle,
                artist = localArtist,
                sourceAppName = localApp,
                sourcePackageName = localPkg,
                artwork = localArtwork,
                artworkUrl = localArtUri ?: serverEnrichedArtUrl,
                activeOrigin = "mobile",
                hasNotificationAccess = hasAccess,
                isSpotifyConnectActive = forceSpotifyApi && spotifyConnected,
                isSpotifyApiConnected = spotifyConnected,
                spotifyDeviceName = sp?.deviceName
            )
        }
        ensurePrefs(appCtx)
        if (hasActiveLocalPlayback && localPlaying) {
            persistPlaybackSnapshot(
                target = if (_controlTarget.value == MusicControlTarget.AUTO) MusicControlTarget.MOBILE else _controlTarget.value,
                wasPlaying = true
            )
        } else if (!useRemote && !localPlaying && _controlTarget.value == MusicControlTarget.MOBILE) {
            persistPlaybackSnapshot(wasPlaying = false)
        } else if (useRemote && remote != null) {
            persistPlaybackSnapshot(
                target = if (remote.origin == "tv") MusicControlTarget.TV else null,
                wasPlaying = remote.isPlaying
            )
        }
    }

    private fun dispatchMediaKey(context: Context, keyCode: Int) {
        val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return
        val now = SystemClock.uptimeMillis()
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun sendMediaButtonToController(controller: MediaController, keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        val up = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return down || up
    }

    /** Ejecuta una acción directamente en el teléfono (o en cualquier parlante vía Spotify Connect si aplica) */
    fun executeLocalAction(context: Context, action: String) {
        val sp = spotifyConnectState
        val forceSpotifyApi = _controlTarget.value == MusicControlTarget.SPOTIFY_API
        val shouldUseSpotifyConnect = _controlTarget.value != MusicControlTarget.MOBILE &&
            _controlTarget.value != MusicControlTarget.TV &&
            sp != null && sp.connected &&
            (forceSpotifyApi || (sp.isActive && _state.value.isSpotifyConnectActive))

        if (shouldUseSpotifyConnect && sp != null) {
            val appCtx = context.applicationContext
            val uid = resolveUserId(appCtx)
            val normalizedAction = action.uppercase()
            if (normalizedAction == "PLAY_PAUSE") {
                _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            }
            scope.launch {
                try {
                    val res = ApiClient.getService(appCtx).controlSpotifyPlayback(
                        SpotifyControlRequest(
                            userId = uid,
                            action = normalizedAction,
                            deviceId = sp.deviceId
                        )
                    )
                    if (res.success && res.data?.isPlaying != null) {
                        _state.value = _state.value.copy(isPlaying = res.data.isPlaying)
                    }
                    delay(450)
                    pollSpotifyConnectIfNeeded(appCtx, force = true, preferFast = true)
                    delay(250)
                    refreshState(appCtx, publishToRemote = TvCastManager.isTvConnected.value)
                } catch (_: Exception) {}
            }
            return
        }

        val controller = getActiveController(context)
        val isRemotePlayback = controller?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        when (action.uppercase()) {
            "PLAY_PAUSE" -> {
                if (controller != null) {
                    val pb = controller.playbackState
                    val actions = pb?.actions ?: 0L
                    when {
                        pb?.state == PlaybackState.STATE_PLAYING && (actions and PlaybackState.ACTION_PAUSE) != 0L -> {
                            controller.transportControls.pause()
                        }
                        pb?.state != PlaybackState.STATE_PLAYING && pb?.state != PlaybackState.STATE_NONE &&
                            (actions and PlaybackState.ACTION_PLAY) != 0L -> {
                            controller.transportControls.play()
                        }
                        else -> {
                            if (!sendMediaButtonToController(controller, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                                if (pb?.state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
                                else controller.transportControls.play()
                            }
                        }
                    }
                } else {
                    dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
            "NEXT" -> {
                if (controller != null) controller.transportControls.skipToNext()
                else dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            }
            "PREVIOUS" -> {
                if (controller != null) controller.transportControls.skipToPrevious()
                else dispatchMediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            }
            "VOLUME_UP" -> {
                if (controller != null && isRemotePlayback && controller.playbackInfo?.volumeControl != 0) {
                    controller.adjustVolume(AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                } else {
                    val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                }
            }
            "VOLUME_DOWN" -> {
                if (controller != null && isRemotePlayback && controller.playbackInfo?.volumeControl != 0) {
                    controller.adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                } else {
                    val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
            }
        }
        refreshState(context, publishToRemote = TvCastManager.isTvConnected.value)
    }

    fun togglePlayPause(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "PLAY_PAUSE")
            _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            return
        }
        executeLocalAction(context, "PLAY_PAUSE")
    }

    fun skipNext(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "NEXT")
            return
        }
        executeLocalAction(context, "NEXT")
    }

    fun skipPrevious(context: Context) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, "PREVIOUS")
            return
        }
        executeLocalAction(context, "PREVIOUS")
    }

    fun adjustVolume(context: Context, raise: Boolean) {
        if (isControllingTvNow()) {
            TvCastManager.sendTvMediaControl(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
            return
        }
        executeLocalAction(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
    }

    fun getMusicApps(context: Context): List<MusicAppOption> {
        val pm = context.packageManager
        return knownApps.map { (id, name, pair) ->
            val (pkg, webUrl) = pair
            val installed = pm.getLaunchIntentForPackage(pkg) != null
            MusicAppOption(
                id = id,
                displayName = name,
                packageName = pkg,
                webFallbackUrl = webUrl,
                isInstalled = installed
            )
        }.sortedByDescending { it.isInstalled }
    }

    /**
     * Abre directamente la app de música que está reproduciendo (o la primera instalada)
     * manteniendo viva Kynectia mediante Foreground Service + modo Picture-in-Picture (PiP).
     */
    fun openActiveMusicAppWithoutClosing(context: Context): Boolean {
        val pm = context.packageManager
        val current = _state.value

        val candidatePkg = buildList {
            current.sourcePackageName?.takeIf { it.isNotBlank() }?.let { add(it) }
            val appName = current.sourceAppName.orEmpty()
            when {
                appName.contains("spotify", true) -> add("com.spotify.music")
                appName.contains("youtube", true) -> add("com.google.android.apps.youtube.music")
                appName.contains("apple", true) -> add("com.apple.android.music")
                appName.contains("amazon", true) -> add("com.amazon.mp3")
                appName.contains("deezer", true) -> add("deezer.android.app")
                appName.contains("tidal", true) -> add("com.aspiro.tidal")
                appName.contains("soundcloud", true) -> add("com.soundcloud.android")
            }
            knownApps.forEach { (_, _, pair) -> add(pair.first) }
        }.distinct().firstOrNull { pkg -> pm.getLaunchIntentForPackage(pkg) != null }

        if (candidatePkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(candidatePkg)
            if (launchIntent != null) {
                WorkoutKeepAliveService.start(context)
                WorkoutKeepAliveService.requestPipOnLeave()
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        }
        return false
    }

    fun launchMusicApp(context: Context, option: MusicAppOption): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(option.packageName)
            if (launchIntent != null) {
                WorkoutKeepAliveService.start(context)
                WorkoutKeepAliveService.requestPipOnLeave()
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                true
            } else {
                val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${option.packageName}")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(marketIntent) }.onFailure {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(option.webFallbackUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(webIntent)
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
