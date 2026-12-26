package com.kynectia.tv.music

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.VolumeProvider
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import com.kynectia.tv.data.SpotifyControlRequest
import com.kynectia.tv.data.SpotifyDeviceItem
import com.kynectia.tv.data.SpotifyNowPlayingData
import com.kynectia.tv.data.SpotifyTransferRequest
import com.kynectia.tv.data.TvApiClient
import com.kynectia.tv.data.TvCommandRequest
import com.kynectia.tv.data.TvMediaNowPlayingPayload
import com.kynectia.tv.data.TvSessionStorage
import com.kynectia.tv.data.TvTrainingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

enum class TvMusicControlTarget(val label: String) {
    AUTO("Auto"),
    TV("Esta TV"),
    MOBILE("Celular"),
    SPOTIFY_API("API Spotify")
}

data class TvMusicAppOption(
    val id: String,
    val displayName: String,
    val candidatePackages: List<String>,
    val installedPackage: String?
)

data class SpotifyVolumeHudState(
    val volumePercent: Int,
    val deviceName: String,
    val isMuted: Boolean = false
)

data class TvMusicPlaybackState(
    val isPlaying: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val sourceAppName: String? = null,
    val sourcePackageName: String? = null,
    val artwork: Bitmap? = null,
    val artworkUrl: String? = null,
    val activeOrigin: String = "tv", // "tv" o "mobile"
    val hasNotificationAccess: Boolean = false,
    val hasLocalSession: Boolean = false,
    val isRemoteCastPlayback: Boolean = false,
    val isSpotifyConnectActive: Boolean = false,
    val isSpotifyApiConnected: Boolean = false,
    val spotifyDeviceName: String? = null,
    val spotifyVolumePercent: Int? = null
)

/**
 * Controlador universal de música en Android TV con sincronización bidireccional
 * de carátula, título, artista y controles con el celular vinculado.
 */
object TvMusicControlManager {
    private val _state = MutableStateFlow(TvMusicPlaybackState())
    val state: StateFlow<TvMusicPlaybackState> = _state.asStateFlow()

    private val _controlTarget = MutableStateFlow(TvMusicControlTarget.AUTO)
    val controlTarget: StateFlow<TvMusicControlTarget> = _controlTarget.asStateFlow()

    private val _spotifyDevices = MutableStateFlow<List<SpotifyDeviceItem>>(emptyList())
    val spotifyDevices: StateFlow<List<SpotifyDeviceItem>> = _spotifyDevices.asStateFlow()

    private val _isLoadingSpotifyDevices = MutableStateFlow(false)
    val isLoadingSpotifyDevices: StateFlow<Boolean> = _isLoadingSpotifyDevices.asStateFlow()

    private val _spotifyStatusMessage = MutableStateFlow<String?>(null)
    val spotifyStatusMessage: StateFlow<String?> = _spotifyStatusMessage.asStateFlow()

    private val _volumeHudState = MutableStateFlow<SpotifyVolumeHudState?>(null)
    val volumeHudState: StateFlow<SpotifyVolumeHudState?> = _volumeHudState.asStateFlow()

    private const val PREFS_NAME = "kynectia_tv_music_prefs"
    private const val KEY_AUTO_RESUME_ENABLED = "tv_music_auto_resume_enabled"
    private const val KEY_LAST_TARGET = "tv_music_last_target"
    private const val KEY_LAST_SPOTIFY_DEVICE_ID = "tv_music_last_spotify_device_id"
    private const val KEY_LAST_SPOTIFY_DEVICE_NAME = "tv_music_last_spotify_device_name"
    private const val KEY_LAST_WAS_PLAYING = "tv_music_last_was_playing"

    @Volatile
    private var musicPrefs: SharedPreferences? = null
    @Volatile
    private var hasAttemptedStartupAutoResume: Boolean = false
    @Volatile
    private var wasBackgroundedOrScreenOff: Boolean = false
    @Volatile
    private var lastAutoResumeTriggeredMs: Long = 0L
    @Volatile
    private var lastScreenOffPauseMs: Long = 0L
    @Volatile
    private var lastAutoTransferFailAtMs: Long = 0L
    private const val AUTO_TRANSFER_FAIL_COOLDOWN_MS = 20_000L
    private var autoResumeJob: Job? = null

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
        val target = TvMusicControlTarget.entries.find { it.name == targetName }
        _lastSavedPlaybackSummary.value = when (target) {
            TvMusicControlTarget.SPOTIFY_API -> if (!devName.isNullOrBlank()) "API Spotify · $devName" else "API Spotify"
            TvMusicControlTarget.TV -> "Audio local en esta TV"
            TvMusicControlTarget.MOBILE -> "Celular vinculado"
            else -> if (!devName.isNullOrBlank()) "API Spotify · $devName" else null
        }
    }

    fun isAutoResumeEnabled(context: Context): Boolean {
        return ensurePrefs(context).getBoolean(KEY_AUTO_RESUME_ENABLED, true)
    }

    fun setAutoResumeEnabled(context: Context, enabled: Boolean) {
        val p = ensurePrefs(context)
        p.edit().putBoolean(KEY_AUTO_RESUME_ENABLED, enabled).apply()
        _autoResumeEnabled.value = enabled
        updateSavedSummaryFromPrefs(p)
        if (enabled) {
            TvKeepAliveService.start(context.applicationContext)
        }
    }

    private fun persistPlaybackSnapshot(
        target: TvMusicControlTarget? = null,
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
     * Inicializa las preferencias musicales y, si la opción de recordar/reanudar está habilitada,
     * restaura el último modo de reproducción y dispositivo (p. ej. API Spotify + parlante activo)
     * reanudando automáticamente al abrir la app o encender la TV.
     */
    fun initAndAutoResumeIfEnabled(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        if (hasAttemptedStartupAutoResume) return
        hasAttemptedStartupAutoResume = true
        triggerAutoResumeIfEnabled(
            context = appCtx,
            forceResumeEvenIfPaused = true,
            retryForPowerOn = true,
            bypassDebounce = false
        )
    }

    /**
     * Se invoca cuando la pantalla de la TV se apaga por completo, se suspende o entra en salvapantallas.
     * Detiene inmediatamente la reproducción musical (Spotify Connect API y sesiones locales de la TV),
     * cancelando cualquier reintento de auto-reanudación pendiente. Conserva el último destino/parlante
     * guardado para que, al volver a encender la TV, pueda reanudarse si la opción está activa.
     */
    fun onScreenTurnedOff(context: Context? = null) {
        wasBackgroundedOrScreenOff = true
        pendingResumeOnNetworkAvailable = false
        autoResumeJob?.cancel()
        autoResumeJob = null

        val appCtx = context?.applicationContext ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastScreenOffPauseMs < 1500L) return
        lastScreenOffPauseMs = now

        val p = ensurePrefs(appCtx)
        val savedTargetName = p.getString(KEY_LAST_TARGET, null)
        val savedTarget = TvMusicControlTarget.entries.find { it.name == savedTargetName }
        val savedDeviceId = p.getString(KEY_LAST_SPOTIFY_DEVICE_ID, null)

        // 1. Pausar sesiones locales activas en la TV (Spotify TV, YouTube Music TV, etc.)
        var pausedAnyLocal = false
        try {
            val controllers = getActiveControllers(appCtx)
            for (controller in controllers) {
                val pbState = controller.playbackState?.state
                if (pbState == PlaybackState.STATE_PLAYING ||
                    pbState == PlaybackState.STATE_BUFFERING ||
                    pbState == PlaybackState.STATE_CONNECTING
                ) {
                    try {
                        controller.transportControls.pause()
                        pausedAnyLocal = true
                    } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {}

        // 2. Respaldo por tecla multimedia explícita PAUSE (nunca PLAY_PAUSE) si hay audio local sonando
        try {
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am?.isMusicActive == true && !pausedAnyLocal) {
                dispatchKey(appCtx, KeyEvent.KEYCODE_MEDIA_PAUSE)
            }
        } catch (_: Exception) {}

        // 3. Actualizar estado visual local a pausado sin sobrescribir KEY_LAST_WAS_PLAYING
        val prevState = _state.value
        _state.value = prevState.copy(isPlaying = false)
        spotifyConnectState = spotifyConnectState?.copy(isPlaying = false)

        // 4. Pausar reproducción en Spotify Connect API (parlante activo) y publicar pausa al servidor
        if (!TvTrainingRepository.isLocalOnlyMode.value) {
            val shouldPauseSpotify = spotifyConnectState?.connected == true ||
                _controlTarget.value == TvMusicControlTarget.SPOTIFY_API ||
                savedTarget == TvMusicControlTarget.SPOTIFY_API ||
                !savedDeviceId.isNullOrBlank()

            val savedSession = TvSessionStorage.getSession()
            val uid = resolveCurrentUserId()
            val targetDeviceId = spotifyConnectState?.deviceId?.takeIf { it.isNotBlank() }
                ?: savedDeviceId?.takeIf { it.isNotBlank() }

            scope.launch {
                if (shouldPauseSpotify) {
                    var ok = false
                    try {
                        val res = TvApiClient.getService().controlSpotifyPlayback(
                            SpotifyControlRequest(
                                userId = uid,
                                action = "PAUSE",
                                deviceId = targetDeviceId
                            )
                        )
                        ok = res.success && res.data?.ok == true
                    } catch (_: Exception) {}
                    if (!ok && targetDeviceId != null) {
                        try {
                            TvApiClient.getService().controlSpotifyPlayback(
                                SpotifyControlRequest(
                                    userId = uid,
                                    action = "PAUSE",
                                    deviceId = null
                                )
                            )
                        } catch (_: Exception) {}
                    }
                }

                if (savedSession != null && savedSession.isPaired && savedSession.sessionId.isNotBlank() &&
                    !prevState.title.isNullOrBlank() && prevState.activeOrigin == "tv"
                ) {
                    try {
                        TvApiClient.getService().publishMediaState(
                            savedSession.sessionId,
                            TvMediaNowPlayingPayload(
                                origin = "tv",
                                isPlaying = false,
                                title = prevState.title,
                                artist = prevState.artist,
                                sourceAppName = prevState.sourceAppName ?: "Android TV",
                                artworkBase64 = null,
                                artworkUrl = prevState.artworkUrl,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    } catch (_: Exception) {}
                }
            }
        }
    }

    fun onScreenTurnedOn(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        wasBackgroundedOrScreenOff = false
        triggerAutoResumeIfEnabled(
            context = appCtx,
            forceResumeEvenIfPaused = true,
            retryForPowerOn = true,
            bypassDebounce = true
        )
    }

    fun onWakeOrColdBoot(context: Context) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        wasBackgroundedOrScreenOff = false
        triggerAutoResumeIfEnabled(
            context = appCtx,
            forceResumeEvenIfPaused = true,
            retryForPowerOn = true,
            bypassDebounce = true
        )
    }

    @Volatile
    private var pendingResumeOnNetworkAvailable: Boolean = false
    @Volatile
    private var networkCallbackRegistered: Boolean = false

    private fun armNetworkReconnectResume(context: Context) {
        val appCtx = context.applicationContext
        pendingResumeOnNetworkAvailable = true
        if (networkCallbackRegistered) return
        try {
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (pendingResumeOnNetworkAvailable && _autoResumeEnabled.value) {
                        pendingResumeOnNetworkAvailable = false
                        triggerAutoResumeIfEnabled(
                            context = appCtx,
                            forceResumeEvenIfPaused = true,
                            retryForPowerOn = true,
                            bypassDebounce = true
                        )
                    }
                }
            })
            networkCallbackRegistered = true
        } catch (_: Exception) {}
    }

    private fun triggerAutoResumeIfEnabled(
        context: Context,
        forceResumeEvenIfPaused: Boolean,
        retryForPowerOn: Boolean = false,
        bypassDebounce: Boolean = false
    ) {
        val appCtx = context.applicationContext
        TvApiClient.init(appCtx)
        TvSessionStorage.init(appCtx)
        val p = ensurePrefs(appCtx)
        if (!p.getBoolean(KEY_AUTO_RESUME_ENABLED, true)) return

        val now = SystemClock.elapsedRealtime()
        if (!bypassDebounce && now - lastAutoResumeTriggeredMs < 3_500L) return
        if (bypassDebounce && autoResumeJob?.isActive == true && now - lastAutoResumeTriggeredMs < 2_500L) return
        lastAutoResumeTriggeredMs = now

        val savedTargetName = p.getString(KEY_LAST_TARGET, null)
        val savedTarget = TvMusicControlTarget.entries.find { it.name == savedTargetName }
        val savedDeviceId = p.getString(KEY_LAST_SPOTIFY_DEVICE_ID, null)
        val savedDeviceName = p.getString(KEY_LAST_SPOTIFY_DEVICE_NAME, null)
        val wasPlaying = p.getBoolean(KEY_LAST_WAS_PLAYING, false)
        val shouldStartPlayback = forceResumeEvenIfPaused || wasPlaying

        if (savedTarget != null) {
            _controlTarget.value =
                if (savedTarget == TvMusicControlTarget.SPOTIFY_API && !TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration) {
                    TvMusicControlTarget.AUTO
                } else {
                    savedTarget
                }
        }

        val shouldResumeSpotifyApi = TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration &&
            (savedTarget == TvMusicControlTarget.SPOTIFY_API ||
                (!savedDeviceId.isNullOrBlank() && (savedTarget == null || savedTarget == TvMusicControlTarget.AUTO)))

        // En encendido normal o instantáneo el Wi-Fi y los parlantes pueden tardar hasta ~35s en reconectar:
        // hacemos reintentos progresivos + hook inmediato al volver la red (ConnectivityManager).
        val retryDelaysMs = if (retryForPowerOn) {
            armNetworkReconnectResume(appCtx)
            longArrayOf(1200L, 2500L, 3500L, 4500L, 6000L, 8000L, 10000L)
        } else {
            longArrayOf(850L, 2500L)
        }

        autoResumeJob?.cancel()
        autoResumeJob = scope.launch {
            for (attemptIdx in retryDelaysMs.indices) {
                delay(retryDelaysMs[attemptIdx])
                if (!_autoResumeEnabled.value) return@launch

                if (shouldResumeSpotifyApi && TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration && !TvTrainingRepository.isLocalOnlyMode.value) {
                    _controlTarget.value = TvMusicControlTarget.SPOTIFY_API
                    val uid = resolveCurrentUserId()
                    try {
                        val nowRes = TvApiClient.getService().getSpotifyNowPlaying(userId = uid)
                        val sp = nowRes.data
                        if (sp != null) {
                            spotifyConnectState = sp
                        }
                        if (sp?.connected == true) {
                            if (sp.isPlaying) {
                                pendingResumeOnNetworkAvailable = false
                                pollSpotifyConnectIfNeeded(force = true, preferFast = true)
                                refreshState(appCtx, publishToServer = true)
                                refreshSpotifyDevices()
                                return@launch
                            }
                            if (shouldStartPlayback) {
                                var targetDeviceId = savedDeviceId?.takeIf { it.isNotBlank() } ?: sp.deviceId
                                var resumed = false
                                val failedRecently = (System.currentTimeMillis() - lastAutoTransferFailAtMs) < AUTO_TRANSFER_FAIL_COOLDOWN_MS
                                if (!targetDeviceId.isNullOrBlank() && !failedRecently) {
                                    try {
                                        val transferRes = TvApiClient.getService().transferSpotifyPlayback(
                                            SpotifyTransferRequest(userId = uid, deviceId = targetDeviceId)
                                        )
                                        resumed = transferRes.success && transferRes.data?.transferred == true
                                        if (!resumed) lastAutoTransferFailAtMs = System.currentTimeMillis()
                                    } catch (_: Exception) {
                                        lastAutoTransferFailAtMs = System.currentTimeMillis()
                                    }
                                }
                                if (!resumed) {
                                    try {
                                        val playRes = TvApiClient.getService().controlSpotifyPlayback(
                                            SpotifyControlRequest(
                                                userId = uid,
                                                action = "PLAY",
                                                deviceId = targetDeviceId
                                            )
                                        )
                                        resumed = playRes.success && playRes.data?.ok == true
                                    } catch (_: Exception) {}
                                }
                                if (!resumed && !failedRecently) {
                                    try {
                                        val devRes = TvApiClient.getService().getSpotifyDevices(userId = uid)
                                        val devices = devRes.data?.devices.orEmpty()
                                        val preferred = devices.firstOrNull { !it.isRestricted && it.id == savedDeviceId }
                                            ?: devices.firstOrNull { !it.isRestricted && !savedDeviceName.isNullOrBlank() && it.name.equals(savedDeviceName, ignoreCase = true) }
                                            ?: devices.firstOrNull { !it.isRestricted }
                                        if (preferred != null && preferred.id.isNotBlank() && preferred.id != targetDeviceId) {
                                            targetDeviceId = preferred.id
                                            val tr = TvApiClient.getService().transferSpotifyPlayback(
                                                SpotifyTransferRequest(userId = uid, deviceId = preferred.id)
                                            )
                                            resumed = tr.success && tr.data?.transferred == true
                                            if (!resumed) lastAutoTransferFailAtMs = System.currentTimeMillis()
                                        }
                                    } catch (_: Exception) {
                                        lastAutoTransferFailAtMs = System.currentTimeMillis()
                                    }
                                }
                                if (!savedDeviceName.isNullOrBlank()) {
                                    _spotifyStatusMessage.value = "Reanudando en $savedDeviceName..."
                                }
                                delay(900)
                                val verify = try {
                                    TvApiClient.getService().getSpotifyNowPlaying(userId = uid).data
                                } catch (_: Exception) { null }
                                if (verify != null) {
                                    spotifyConnectState = verify
                                }
                                refreshState(appCtx, publishToServer = true)
                                refreshSpotifyDevices()
                                if (resumed || verify?.isPlaying == true) {
                                    pendingResumeOnNetworkAvailable = false
                                    return@launch
                                }
                            } else {
                                refreshState(appCtx, publishToServer = true)
                                return@launch
                            }
                        }
                    } catch (_: Exception) {
                        // Wi-Fi aún reconectando tras encendido de la TV: continuar al siguiente reintento
                    }
                } else if (savedTarget == TvMusicControlTarget.TV && shouldStartPlayback) {
                    try {
                        if (TvBluetoothAudioManager.hasPermissions(appCtx)) {
                            TvBluetoothAudioManager.forceConnectDefault(appCtx)
                        }
                    } catch (_: Exception) {}
                    refreshState(appCtx, publishToServer = false)
                    if (_state.value.isPlaying) return@launch
                    dispatchKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY)
                    delay(700)
                    refreshState(appCtx, publishToServer = true)
                    if (_state.value.isPlaying) return@launch
                } else if (savedTarget == TvMusicControlTarget.MOBILE && shouldStartPlayback) {
                    refreshState(appCtx, publishToServer = false)
                    if (_state.value.isPlaying) return@launch
                    sendCommandToMobile("MEDIA_PLAY_PAUSE")
                    return@launch
                } else if (shouldStartPlayback && !TvTrainingRepository.isLocalOnlyMode.value) {
                    val uid = resolveCurrentUserId()
                    try {
                        val nowRes = TvApiClient.getService().getSpotifyNowPlaying(userId = uid)
                        val sp = nowRes.data
                        if (sp?.connected == true) {
                            spotifyConnectState = sp
                            if (sp.isPlaying) {
                                refreshState(appCtx, publishToServer = true)
                                return@launch
                            }
                            val targetId = savedDeviceId?.takeIf { it.isNotBlank() } ?: sp.deviceId
                            if (!targetId.isNullOrBlank()) {
                                TvApiClient.getService().transferSpotifyPlayback(
                                    SpotifyTransferRequest(userId = uid, deviceId = targetId)
                                )
                            } else {
                                TvApiClient.getService().controlSpotifyPlayback(
                                    SpotifyControlRequest(userId = uid, action = "PLAY")
                                )
                            }
                            delay(800)
                            pollSpotifyConnectIfNeeded(force = true, preferFast = true)
                            refreshState(appCtx, publishToServer = true)
                            if (spotifyConnectState?.isPlaying == true) return@launch
                        } else {
                            refreshState(appCtx, publishToServer = false)
                            if (!_state.value.isPlaying && !_state.value.title.isNullOrBlank()) {
                                dispatchKey(appCtx, KeyEvent.KEYCODE_MEDIA_PLAY)
                                return@launch
                            }
                        }
                    } catch (_: Exception) {
                        // Seguir reintentando hasta que vuelva Wi-Fi
                    }
                }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var spotifyVolumeSendJob: Job? = null
    private var volumeHudHideJob: Job? = null

    @Volatile
    private var optimisticSpotifyVolume: Int? = null
    @Volatile
    private var lastVolumeChangeAtMs: Long = 0L
    @Volatile
    private var volumeBeforeMute: Int = 40

    @Volatile
    private var isTvUiInForeground: Boolean = false
    @Volatile
    private var remoteVolumeSession: MediaSession? = null
    @Volatile
    private var volumeBroadcastReceiver: BroadcastReceiver? = null
    @Volatile
    private var ignoreSystemVolumeUntilMs: Long = 0L
    @Volatile
    private var lastHandledVolumeEventAtMs: Long = 0L

    @Volatile
    private var remoteMobileMedia: TvMediaNowPlayingPayload? = null
    @Volatile
    private var cachedRemoteBase64Hash: Int = 0
    @Volatile
    private var cachedRemoteBitmap: Bitmap? = null

    @Volatile
    private var lastPublishedSignature: String = ""
    @Volatile
    private var lastPublishedAtMs: Long = 0L

    @Volatile
    private var spotifyConnectState: SpotifyNowPlayingData? = null
    @Volatile
    private var lastSpotifyPollMs: Long = 0L
    @Volatile
    private var spotifyPollInFlight: Boolean = false

    private fun resolveCurrentUserId(): Int {
        return TvSessionStorage.getAthleteId() ?: TvSessionStorage.getSession()?.athleteId?.takeIf { it > 0 } ?: 1
    }

    private fun pollSpotifyConnectIfNeeded(force: Boolean = false, preferFast: Boolean = false) {
        if (TvTrainingRepository.isLocalOnlyMode.value) return
        if (!TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration) {
            spotifyConnectState = null
            _spotifyDevices.value = emptyList()
            if (_controlTarget.value == TvMusicControlTarget.SPOTIFY_API) {
                _controlTarget.value = TvMusicControlTarget.AUTO
            }
            return
        }
        if (spotifyPollInFlight) return
        val now = System.currentTimeMillis()
        val prev = spotifyConnectState
        val intervalMs = when {
            force -> 0L
            prev == null -> 5_000L
            !prev.connected -> 15_000L
            preferFast -> 3_000L
            else -> 12_000L
        }
        if (now - lastSpotifyPollMs < intervalMs) return
        lastSpotifyPollMs = now
        spotifyPollInFlight = true
        val uid = resolveCurrentUserId()
        scope.launch {
            try {
                val res = TvApiClient.getService().getSpotifyNowPlaying(userId = uid)
                if (res.success && res.data != null) {
                    spotifyConnectState = res.data
                }
            } catch (_: Exception) {
            } finally {
                spotifyPollInFlight = false
            }
        }
    }

    private val knownTvApps = listOf(
        Triple("spotify", "Spotify", listOf("com.spotify.tv.android", "com.spotify.music")),
        Triple("yt_music", "YouTube Music", listOf("com.google.android.youtube.tvmusic", "com.google.android.apps.youtube.music", "com.google.android.youtube.tv")),
        Triple("apple_music", "Apple Music", listOf("com.apple.android.music")),
        Triple("amazon_music", "Amazon Music", listOf("com.amazon.music.tv", "com.amazon.mp3")),
        Triple("deezer", "Deezer", listOf("deezer.android.tv", "deezer.android.app")),
        Triple("tidal", "TIDAL", listOf("com.aspiro.tidal")),
        Triple("local_audio", "Audio TV", listOf("com.tcl.audioplayer"))
    )

    fun setControlTarget(target: TvMusicControlTarget) {
        val effectiveTarget =
            if (target == TvMusicControlTarget.SPOTIFY_API && !TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration) {
                TvMusicControlTarget.AUTO
            } else {
                target
            }
        _controlTarget.value = effectiveTarget
        persistPlaybackSnapshot(target = effectiveTarget)
        if (effectiveTarget == TvMusicControlTarget.SPOTIFY_API) {
            pollSpotifyConnectIfNeeded(force = true, preferFast = true)
            refreshSpotifyDevices()
        }
    }

    fun clearSpotifyStatusMessage() {
        _spotifyStatusMessage.value = null
    }

    fun refreshSpotifyDevices() {
        if (TvTrainingRepository.isLocalOnlyMode.value || !TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration) {
            _spotifyDevices.value = emptyList()
            _isLoadingSpotifyDevices.value = false
            return
        }
        val uid = resolveCurrentUserId()
        _isLoadingSpotifyDevices.value = true
        scope.launch {
            try {
                val res = TvApiClient.getService().getSpotifyDevices(userId = uid)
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
        if (TvTrainingRepository.isLocalOnlyMode.value || !TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration || device.id.isBlank()) return
        val uid = resolveCurrentUserId()
        _spotifyStatusMessage.value = "Cambiando a ${device.name}..."
        scope.launch {
            try {
                val res = TvApiClient.getService().transferSpotifyPlayback(
                    SpotifyTransferRequest(userId = uid, deviceId = device.id)
                )
                if (res.success && res.data?.transferred == true) {
                    _spotifyDevices.value = _spotifyDevices.value.map {
                        it.copy(isActive = it.id == device.id)
                    }
                    _spotifyStatusMessage.value = "Reproduciendo en ${device.name}"
                    if (_controlTarget.value != TvMusicControlTarget.SPOTIFY_API) {
                        _controlTarget.value = TvMusicControlTarget.SPOTIFY_API
                    }
                    persistPlaybackSnapshot(
                        target = TvMusicControlTarget.SPOTIFY_API,
                        spotifyDeviceId = device.id,
                        spotifyDeviceName = device.name,
                        wasPlaying = true
                    )
                    delay(650)
                    pollSpotifyConnectIfNeeded(force = true, preferFast = true)
                    delay(350)
                    refreshState(context, publishToServer = true)
                    refreshSpotifyDevices()
                } else {
                    _spotifyStatusMessage.value = res.message ?: "No se pudo cambiar a ${device.name}"
                }
            } catch (e: Exception) {
                _spotifyStatusMessage.value = "Error cambiando parlante: ${e.localizedMessage ?: "sin conexión"}"
            }
        }
    }

    fun onTvUiForegroundChanged(context: Context, inForeground: Boolean) {
        val appCtx = context.applicationContext
        isTvUiInForeground = inForeground
        if (inForeground) {
            // Desactivado: el volumen del modo actual se controla exclusivamente con las teclas asignadas en Configuración
            unregisterSystemVolumeObserver(appCtx)
            releaseRemoteVolumeSession()
            if (wasBackgroundedOrScreenOff) {
                wasBackgroundedOrScreenOff = false
                triggerAutoResumeIfEnabled(appCtx, forceResumeEvenIfPaused = true, retryForPowerOn = true)
            }
        } else {
            wasBackgroundedOrScreenOff = true
            unregisterSystemVolumeObserver(appCtx)
            releaseRemoteVolumeSession()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun syncRemoteVolumeSession(context: Context) {
        // Desactivado: solo funcionan las teclas de volumen asignadas en Configuración
        releaseRemoteVolumeSession()
    }

    private fun releaseRemoteVolumeSession() {
        try {
            remoteVolumeSession?.isActive = false
            remoteVolumeSession?.release()
        } catch (_: Exception) {}
        remoteVolumeSession = null
    }

    private fun registerSystemVolumeObserver(context: Context) {
        if (volumeBroadcastReceiver != null) return
        val appCtx = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent?) {
                if (intent?.action != "android.media.VOLUME_CHANGED_ACTION") return
                if (!isTvUiInForeground || !isSpotifyApiControlActive()) return
                val now = SystemClock.elapsedRealtime()
                if (now < ignoreSystemVolumeUntilMs) return
                // Evitar doble disparo si dispatchKeyEvent o VolumeProvider ya procesó la tecla
                if (now - lastHandledVolumeEventAtMs < 180L) return

                val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                if (streamType != AudioManager.STREAM_MUSIC) return
                val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                val prevVol = intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)
                if (newVol < 0 || prevVol < 0 || newVol == prevVol) return

                val delta = if (newVol > prevVol) 5 else -5
                lastHandledVolumeEventAtMs = now
                adjustSpotifyVolumeStep(appCtx, delta)

                // Restaurar el volumen interno del televisor sin mostrar diálogo del sistema
                try {
                    val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am != null) {
                        val maxStream = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        // Mantener un margen mínimo (1..max-1) para que Vol+/Vol- siempre puedan generar delta
                        val safeRestore = prevVol.coerceIn(1.coerceAtMost(maxStream), (maxStream - 1).coerceAtLeast(0))
                        ignoreSystemVolumeUntilMs = SystemClock.elapsedRealtime() + 350L
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, safeRestore, 0)
                    }
                } catch (_: Exception) {}
            }
        }
        try {
            val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appCtx.registerReceiver(receiver, filter)
            }
            volumeBroadcastReceiver = receiver
        } catch (_: Exception) {}
    }

    private fun unregisterSystemVolumeObserver(context: Context) {
        val r = volumeBroadcastReceiver ?: return
        try {
            context.applicationContext.unregisterReceiver(r)
        } catch (_: Exception) {}
        volumeBroadcastReceiver = null
    }

    fun isSpotifyApiControlActive(): Boolean {
        if (!TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration) {
            return false
        }
        if (_controlTarget.value == TvMusicControlTarget.TV || _controlTarget.value == TvMusicControlTarget.MOBILE) {
            return false
        }
        val s = _state.value
        return s.isSpotifyConnectActive ||
            (_controlTarget.value == TvMusicControlTarget.SPOTIFY_API && s.isSpotifyApiConnected)
    }

    fun adjustSpotifyVolumeStep(context: Context, deltaPercent: Int) {
        if (!isSpotifyApiControlActive()) return
        val sp = spotifyConnectState
        val baseVol = optimisticSpotifyVolume
            ?: _state.value.spotifyVolumePercent
            ?: sp?.volumePercent
            ?: 40
        val nextVol = (baseVol + deltaPercent).coerceIn(0, 100)
        if (nextVol > 0) {
            volumeBeforeMute = nextVol
        }
        applyOptimisticSpotifyVolume(context, nextVol)
    }

    /**
     * Ajusta el volumen según el modo actual de reproducción de la cuenta
     * (API Spotify si está activa y permitida, o volumen multimedia de la TV / Bluetooth).
     */
    fun adjustCurrentPlaybackVolume(context: Context, isUp: Boolean) {
        if (isSpotifyApiControlActive()) {
            adjustSpotifyVolumeStep(context, if (isUp) 5 else -5)
        } else {
            executeAction(context, if (isUp) "VOLUME_UP" else "VOLUME_DOWN")
        }
    }

    fun getCurrentPlaybackVolumeModeLabel(): String {
        return when {
            isSpotifyApiControlActive() -> "API Spotify"
            isControllingMobileNow() -> "Celular vinculado"
            else -> "Audio TV / Bluetooth"
        }
    }

    fun toggleSpotifyMute(context: Context) {
        if (!isSpotifyApiControlActive()) return
        val curVol = optimisticSpotifyVolume
            ?: _state.value.spotifyVolumePercent
            ?: spotifyConnectState?.volumePercent
            ?: 40
        val nextVol = if (curVol > 0) {
            volumeBeforeMute = curVol
            0
        } else {
            volumeBeforeMute.coerceIn(10, 100)
        }
        applyOptimisticSpotifyVolume(context, nextVol)
    }

    private fun applyOptimisticSpotifyVolume(context: Context, targetVol: Int) {
        val clamped = targetVol.coerceIn(0, 100)
        val deviceName = _state.value.spotifyDeviceName
            ?: spotifyConnectState?.deviceName
            ?: "Spotify Connect"
        val deviceId = spotifyConnectState?.deviceId

        optimisticSpotifyVolume = clamped
        lastVolumeChangeAtMs = System.currentTimeMillis()
        _state.value = _state.value.copy(spotifyVolumePercent = clamped)
        _volumeHudState.value = SpotifyVolumeHudState(
            volumePercent = clamped,
            deviceName = deviceName,
            isMuted = clamped == 0
        )

        volumeHudHideJob?.cancel()
        volumeHudHideJob = scope.launch {
            delay(2300L)
            _volumeHudState.value = null
        }

        // Debounce de 200ms para que múltiples pulsaciones rápidas de Vol+/Vol- se sientan fluidas y envíen 1 sola petición limpia
        val uid = resolveCurrentUserId()
        spotifyVolumeSendJob?.cancel()
        spotifyVolumeSendJob = scope.launch {
            delay(200L)
            try {
                val res = TvApiClient.getService().controlSpotifyPlayback(
                    SpotifyControlRequest(
                        userId = uid,
                        action = "SET_VOLUME",
                        deviceId = deviceId,
                        volumePercent = clamped
                    )
                )
                if (res.success && res.data?.volumePercent != null) {
                    optimisticSpotifyVolume = res.data.volumePercent
                    _state.value = _state.value.copy(spotifyVolumePercent = res.data.volumePercent)
                }
            } catch (_: Exception) {}
        }
    }

    fun isControllingMobileNow(): Boolean {
        if (_controlTarget.value == TvMusicControlTarget.SPOTIFY_API) return false
        if (_state.value.isSpotifyConnectActive && _controlTarget.value == TvMusicControlTarget.AUTO) return false
        val paired = TvSessionStorage.getSession()?.isPaired == true && !TvTrainingRepository.isLocalOnlyMode.value
        if (!paired) return false
        return when (_controlTarget.value) {
            TvMusicControlTarget.TV -> false
            TvMusicControlTarget.SPOTIFY_API -> false
            TvMusicControlTarget.MOBILE -> true
            TvMusicControlTarget.AUTO -> {
                val s = _state.value
                (s.activeOrigin == "mobile" && (!s.hasLocalSession || s.isRemoteCastPlayback)) ||
                    (s.isRemoteCastPlayback && remoteMobileMedia?.origin == "mobile" &&
                        (remoteMobileMedia?.isPlaying == true || !remoteMobileMedia?.title.isNullOrBlank()))
            }
        }
    }

    fun openNotificationAccessSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            } catch (_: Exception) {}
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

    private fun hasListenerPermission(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            val expected = ComponentName(context, TvMusicListenerService::class.java).flattenToString()
            flat.contains(expected) || flat.contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    private fun getActiveControllers(context: Context): List<MediaController> {
        if (!hasListenerPermission(context)) return emptyList()
        return try {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return emptyList()
            val component = ComponentName(context, TvMusicListenerService::class.java)
            msm.getActiveSessions(component)
                .filter { it.packageName != context.packageName }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun getActiveController(context: Context): MediaController? {
        val controllers = getActiveControllers(context)
        return controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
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

    fun clearSessionMediaState(context: Context) {
        autoResumeJob?.cancel()
        ensurePrefs(context).edit()
            .remove(KEY_LAST_TARGET)
            .remove(KEY_LAST_SPOTIFY_DEVICE_ID)
            .remove(KEY_LAST_SPOTIFY_DEVICE_NAME)
            .remove(KEY_LAST_WAS_PLAYING)
            .apply()
        spotifyConnectState = null
        remoteMobileMedia = null
        lastSpotifyPollMs = 0L
        _spotifyDevices.value = emptyList()
        _spotifyStatusMessage.value = null
        _volumeHudState.value = null
        _controlTarget.value = TvMusicControlTarget.AUTO
        _state.value = TvMusicPlaybackState(
            hasNotificationAccess = _state.value.hasNotificationAccess
        )
    }

    fun applyRemoteMediaState(remote: TvMediaNowPlayingPayload) {
        val src = remote.sourceAppName.orEmpty()
        val isSpotifyApiEcho = src.contains("api spotify", ignoreCase = true) ||
            src.startsWith("spotify ·", ignoreCase = true)
        if (!TvTrainingRepository.userSubscription.value.features.allowSpotifyIntegration && isSpotifyApiEcho) {
            remoteMobileMedia = null
            if (_state.value.sourceAppName.orEmpty().let {
                    it.contains("api spotify", ignoreCase = true) || it.startsWith("spotify ·", ignoreCase = true)
                }
            ) {
                _state.value = TvMusicPlaybackState(
                    hasNotificationAccess = _state.value.hasNotificationAccess
                )
            }
            return
        }
        remoteMobileMedia = remote
        val cur = _state.value

        // Cuando API Spotify está activa o seleccionada, es la única fuente autoritativa:
        // jamás sobrescribir título ni carátula con el eco de mediaState del servidor.
        if (cur.isSpotifyConnectActive || _controlTarget.value == TvMusicControlTarget.SPOTIFY_API) {
            return
        }

        val hasPayload = remote.isPlaying || !remote.title.isNullOrBlank()
        if (remote.origin == "mobile") {
            val localPlaying = cur.activeOrigin == "tv" && cur.isPlaying
            if (!localPlaying && (remote.isPlaying || cur.title.isNullOrBlank())) {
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
        } else if (remote.origin == "tv" && hasPayload) {
            // Eco desde el servidor del estado de la TV: solo enriquecer artworkUrl si coincide EXACTAMENTE con la canción actual
            if (!cur.title.isNullOrBlank() && remote.title.equals(cur.title, ignoreCase = true)) {
                if (cur.artwork == null && cur.artworkUrl.isNullOrBlank() && !remote.artworkUrl.isNullOrBlank()) {
                    _state.value = cur.copy(artworkUrl = remote.artworkUrl)
                }
            } else if (cur.title.isNullOrBlank() && !cur.hasLocalSession) {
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
        } else if (!hasPayload && cur.activeOrigin == remote.origin && !cur.hasLocalSession) {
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

    fun refreshState(context: Context, publishToServer: Boolean = true) {
        val appCtx = context.applicationContext
        ensurePrefs(appCtx)
        val hasAccess = hasListenerPermission(appCtx)
        val controller = getActiveController(appCtx)

        var localPlaying = false
        var localTitle: String? = null
        var localArtist: String? = null
        var localApp: String? = null
        var localPkg: String? = null
        var localArtwork: Bitmap? = null
        var localArtUri: String? = null
        var localIsRemoteCast = false

        if (controller != null) {
            val meta = controller.metadata
            val pbState = controller.playbackState
            localIsRemoteCast =
                controller.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE ||
                    pbState?.state == PlaybackState.STATE_NONE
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
            localPlaying = pbState?.state == PlaybackState.STATE_PLAYING
            localApp = when {
                controller.packageName.contains("spotify", true) -> "Spotify"
                controller.packageName.contains("youtube", true) -> "YouTube Music"
                controller.packageName.contains("apple", true) -> "Apple Music"
                controller.packageName.contains("amazon", true) -> "Amazon Music"
                controller.packageName.contains("deezer", true) -> "Deezer"
                controller.packageName.contains("tidal", true) -> "TIDAL"
                else -> "Música TV"
            }
        }

        // Si Spotify TV pasó a Spotify Connect en otro altavoz (volumeType=REMOTE / state=NONE),
        // no debe bloquear el control ni la sincronización desde el celular.
        val hasLocalRealTrack = controller != null && (localPlaying || !localTitle.isNullOrBlank())
        val hasActiveLocalPlayback = hasLocalRealTrack && !localIsRemoteCast

        // Consultar Spotify Connect en segundo plano cuando:
        // - El usuario eligió explícitamente el modo "API Spotify"
        // - No hay reproducción local activa en la TV
        // - Spotify TV está en modo observador remoto (PLAYBACK_TYPE_REMOTE / STATE_NONE)
        val forceSpotifyApi = _controlTarget.value == TvMusicControlTarget.SPOTIFY_API
        val forceTv = _controlTarget.value == TvMusicControlTarget.TV
        val forceMobile = _controlTarget.value == TvMusicControlTarget.MOBILE

        pollSpotifyConnectIfNeeded(
            force = false,
            preferFast = forceSpotifyApi || localIsRemoteCast || !hasActiveLocalPlayback
        )

        val sp = spotifyConnectState
        val spotifyConnected = sp?.connected == true
        val useSpotifyConnect = !forceTv && !forceMobile && spotifyConnected && (
            (forceSpotifyApi && (sp?.isActive == true || !sp?.title.isNullOrBlank())) ||
                (sp?.isActive == true && !sp.title.isNullOrBlank() && (!hasActiveLocalPlayback || localIsRemoteCast))
        )

        val savedSession = TvSessionStorage.getSession()

        if (useSpotifyConnect && sp != null) {
            val deviceSuffix = sp.deviceName?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
            val recentlyAdjustedVol = System.currentTimeMillis() - lastVolumeChangeAtMs < 2500L
            val effectiveVol = if (recentlyAdjustedVol) {
                optimisticSpotifyVolume ?: sp.volumePercent
            } else {
                optimisticSpotifyVolume = sp.volumePercent
                sp.volumePercent
            }
            _state.value = _state.value.copy(
                isPlaying = sp.isPlaying,
                title = sp.title,
                artist = sp.artist,
                sourceAppName = "Spotify$deviceSuffix",
                sourcePackageName = "com.spotify.tv.android",
                artwork = null,
                artworkUrl = sp.artworkUrl,
                activeOrigin = "tv",
                hasNotificationAccess = hasAccess,
                hasLocalSession = hasActiveLocalPlayback,
                isRemoteCastPlayback = true,
                isSpotifyConnectActive = true,
                isSpotifyApiConnected = true,
                spotifyDeviceName = sp.deviceName,
                spotifyVolumePercent = effectiveVol
            )
            persistPlaybackSnapshot(
                target = if (_controlTarget.value == TvMusicControlTarget.AUTO || _controlTarget.value == TvMusicControlTarget.SPOTIFY_API) {
                    TvMusicControlTarget.SPOTIFY_API
                } else _controlTarget.value,
                spotifyDeviceId = sp.deviceId,
                spotifyDeviceName = sp.deviceName,
                wasPlaying = sp.isPlaying
            )
            syncRemoteVolumeSession(appCtx)
            // Mantener actualizado mediaState del servidor con la canción real de Spotify Connect (sin eco inverso)
            if (publishToServer && !sp.title.isNullOrBlank() &&
                !TvTrainingRepository.isLocalOnlyMode.value &&
                savedSession != null && savedSession.isPaired && savedSession.sessionId.isNotBlank()
            ) {
                val sig = "sp|${sp.isPlaying}|${sp.title}|${sp.artist}|${sp.deviceName}|${sp.artworkUrl}"
                val now = System.currentTimeMillis()
                if (sig != lastPublishedSignature || (sp.isPlaying && now - lastPublishedAtMs > 12_000L)) {
                    lastPublishedSignature = sig
                    lastPublishedAtMs = now
                    val sessionId = savedSession.sessionId
                    val payload = TvMediaNowPlayingPayload(
                        origin = "tv",
                        isPlaying = sp.isPlaying,
                        title = sp.title,
                        artist = sp.artist,
                        sourceAppName = "Spotify$deviceSuffix",
                        artworkBase64 = null,
                        artworkUrl = sp.artworkUrl,
                        updatedAt = now
                    )
                    scope.launch {
                        try {
                            TvApiClient.getService().publishMediaState(sessionId, payload)
                        } catch (_: Exception) {}
                    }
                }
            }
            return
        }

        // Publicar al backend SOLO cuando hay reproducción local real y activa en la TV (nunca sesiones remotas obsoletas)
        if (publishToServer &&
            hasActiveLocalPlayback && !localTitle.isNullOrBlank() &&
            !TvTrainingRepository.isLocalOnlyMode.value &&
            savedSession != null && savedSession.isPaired && savedSession.sessionId.isNotBlank()
        ) {
            val sig = "$localPlaying|$localTitle|$localArtist|$localApp|${localArtwork != null}|$localArtUri"
            val now = System.currentTimeMillis()
            val shouldPublish = sig != lastPublishedSignature || (localPlaying && now - lastPublishedAtMs > 10_000L)
            if (shouldPublish) {
                lastPublishedSignature = sig
                lastPublishedAtMs = now
                val sessionId = savedSession.sessionId
                val payload = TvMediaNowPlayingPayload(
                    origin = "tv",
                    isPlaying = localPlaying,
                    title = localTitle,
                    artist = localArtist,
                    sourceAppName = localApp ?: "Android TV",
                    artworkBase64 = encodeArtworkToBase64(localArtwork),
                    artworkUrl = localArtUri,
                    updatedAt = now
                )
                scope.launch {
                    try {
                        val res = TvApiClient.getService().publishMediaState(sessionId, payload)
                        if (res.success && res.data != null) {
                            applyRemoteMediaState(res.data)
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        // Mezclar pista local de TV vs pista sincronizada desde el servidor/celular
        // Evitar alternar con estados remotos obsoletos cuando se pausa la pista local de TV
        val remote = remoteMobileMedia
        val remoteHasTrack = remote != null && (remote.isPlaying || !remote.title.isNullOrBlank())
        val useRemote = !forceTv && !forceSpotifyApi && remote != null && remoteHasTrack && !(hasActiveLocalPlayback && localPlaying) && (
            (remote.origin == "mobile" && (remote.isPlaying || !hasActiveLocalPlayback)) ||
            (remote.origin == "tv" && !hasLocalRealTrack)
        )

        if (useRemote) {
            _state.value = _state.value.copy(
                isPlaying = remote.isPlaying,
                title = remote.title,
                artist = remote.artist,
                sourceAppName = remote.sourceAppName ?: if (remote.origin == "mobile") "Celular" else "Android TV",
                artwork = decodeArtworkBase64(remote.artworkBase64),
                artworkUrl = remote.artworkUrl,
                activeOrigin = remote.origin,
                hasNotificationAccess = hasAccess,
                hasLocalSession = hasActiveLocalPlayback,
                isRemoteCastPlayback = localIsRemoteCast,
                isSpotifyConnectActive = forceSpotifyApi && spotifyConnected,
                isSpotifyApiConnected = spotifyConnected,
                spotifyDeviceName = sp?.deviceName
            )
        } else {
            val serverEnrichedArtUrl = remoteMobileMedia
                ?.takeIf { it.origin == "tv" && it.title == localTitle }
                ?.artworkUrl
            _state.value = _state.value.copy(
                isPlaying = localPlaying,
                title = localTitle,
                artist = localArtist,
                sourceAppName = localApp,
                sourcePackageName = localPkg,
                artwork = localArtwork,
                artworkUrl = localArtUri ?: serverEnrichedArtUrl,
                activeOrigin = "tv",
                hasNotificationAccess = hasAccess,
                hasLocalSession = hasActiveLocalPlayback,
                isRemoteCastPlayback = localIsRemoteCast,
                isSpotifyConnectActive = forceSpotifyApi && spotifyConnected,
                isSpotifyApiConnected = spotifyConnected,
                spotifyDeviceName = sp?.deviceName
            )
        }
        if (hasActiveLocalPlayback && localPlaying) {
            persistPlaybackSnapshot(
                target = if (_controlTarget.value == TvMusicControlTarget.AUTO) TvMusicControlTarget.TV else _controlTarget.value,
                wasPlaying = true
            )
        } else if (!useRemote && !localPlaying && _controlTarget.value == TvMusicControlTarget.TV) {
            persistPlaybackSnapshot(wasPlaying = false)
        } else if (useRemote && remote != null) {
            persistPlaybackSnapshot(
                target = if (remote.origin == "mobile") TvMusicControlTarget.MOBILE else null,
                wasPlaying = remote.isPlaying
            )
        }
        syncRemoteVolumeSession(appCtx)
    }

    private fun dispatchKey(context: Context, keyCode: Int) {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun sendCommandToMobile(command: String) {
        val session = TvSessionStorage.getSession() ?: return
        if (!session.isPaired || session.sessionId.isBlank() || TvTrainingRepository.isLocalOnlyMode.value) return
        scope.launch {
            try {
                TvApiClient.getService().sendRemoteCommand(
                    TvCommandRequest(sessionId = session.sessionId, command = command)
                )
            } catch (_: Exception) {}
        }
    }

    private fun sendMediaButtonToController(controller: MediaController, keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        val up = controller.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return down || up
    }

    /** Ejecuta una acción directamente en la TV (o en cualquier parlante vía Spotify Connect si aplica) */
    fun executeAction(context: Context, action: String) {
        val sp = spotifyConnectState
        val forceSpotifyApi = _controlTarget.value == TvMusicControlTarget.SPOTIFY_API
        val shouldUseSpotifyConnect = _controlTarget.value != TvMusicControlTarget.TV &&
            sp != null && sp.connected &&
            (forceSpotifyApi || (sp.isActive && (_state.value.isSpotifyConnectActive || _state.value.isRemoteCastPlayback || !_state.value.hasLocalSession)))

        if (shouldUseSpotifyConnect && sp != null) {
            val uid = resolveCurrentUserId()
            val normalizedAction = action.uppercase()
            if (normalizedAction == "PLAY_PAUSE") {
                _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            }
            scope.launch {
                try {
                    val res = TvApiClient.getService().controlSpotifyPlayback(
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
                    pollSpotifyConnectIfNeeded(force = true, preferFast = true)
                    delay(250)
                    refreshState(context, publishToServer = true)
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
                            // En sesiones remotas / STATE_NONE (p. ej. Spotify Connect), enviar botón multimedia directo al controller
                            if (!sendMediaButtonToController(controller, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
                                if (pb?.state == PlaybackState.STATE_PLAYING) controller.transportControls.pause()
                                else controller.transportControls.play()
                            }
                        }
                    }
                } else {
                    dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
            "NEXT" -> {
                if (controller != null) {
                    if (isRemotePlayback && controller.playbackState?.state == PlaybackState.STATE_NONE) {
                        sendMediaButtonToController(controller, KeyEvent.KEYCODE_MEDIA_NEXT)
                    }
                    controller.transportControls.skipToNext()
                } else {
                    dispatchKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
                }
            }
            "PREVIOUS" -> {
                if (controller != null) {
                    if (isRemotePlayback && controller.playbackState?.state == PlaybackState.STATE_NONE) {
                        sendMediaButtonToController(controller, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    }
                    controller.transportControls.skipToPrevious()
                } else {
                    dispatchKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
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
        refreshState(context)
        scope.launch {
            delay(350)
            refreshState(context, publishToServer = true)
        }
    }

    fun togglePlayPause(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_PLAY_PAUSE")
            _state.value = _state.value.copy(isPlaying = !_state.value.isPlaying)
            return
        }
        executeAction(context, "PLAY_PAUSE")
    }

    fun skipNext(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_NEXT")
            return
        }
        executeAction(context, "NEXT")
    }

    fun skipPrevious(context: Context) {
        if (isControllingMobileNow()) {
            sendCommandToMobile("MEDIA_PREVIOUS")
            return
        }
        executeAction(context, "PREVIOUS")
    }

    fun adjustVolume(context: Context, raise: Boolean) {
        if (isSpotifyApiControlActive()) {
            adjustSpotifyVolumeStep(context, if (raise) 5 else -5)
            return
        }
        if (isControllingMobileNow()) {
            sendCommandToMobile(if (raise) "MEDIA_VOLUME_UP" else "MEDIA_VOLUME_DOWN")
            return
        }
        executeAction(context, if (raise) "VOLUME_UP" else "VOLUME_DOWN")
    }

    fun getMusicApps(context: Context): List<TvMusicAppOption> {
        val pm = context.packageManager
        return knownTvApps.map { (id, name, pkgs) ->
            val foundPkg = pkgs.firstOrNull { pkg ->
                pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
            }
            TvMusicAppOption(
                id = id,
                displayName = name,
                candidatePackages = pkgs,
                installedPackage = foundPkg
            )
        }.sortedByDescending { it.installedPackage != null }
    }

    /**
     * Abre la app musical activa en la TV (Spotify TV, YouTube Music TV, etc.) iniciando
     * antes TvKeepAliveService para que Android TV no cierre Kynectia TV en segundo plano.
     */
    fun openActiveMusicAppWithoutClosing(context: Context): Boolean {
        val pm = context.packageManager
        val current = _state.value

        val candidatePackages = buildList {
            current.sourcePackageName?.takeIf { it.isNotBlank() }?.let { add(it) }
            val appName = current.sourceAppName.orEmpty()
            when {
                appName.contains("spotify", true) -> {
                    add("com.spotify.tv.android")
                    add("com.spotify.music")
                }
                appName.contains("youtube", true) -> {
                    add("com.google.android.youtube.tvmusic")
                    add("com.google.android.apps.youtube.music")
                    add("com.google.android.youtube.tv")
                }
                appName.contains("apple", true) -> add("com.apple.android.music")
                appName.contains("amazon", true) -> {
                    add("com.amazon.music.tv")
                    add("com.amazon.mp3")
                }
                appName.contains("deezer", true) -> {
                    add("deezer.android.tv")
                    add("deezer.android.app")
                }
                appName.contains("tidal", true) -> add("com.aspiro.tidal")
            }
            knownTvApps.forEach { (_, _, pkgs) -> addAll(pkgs) }
        }.distinct()

        val foundPkg = candidatePackages.firstOrNull { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null
        } ?: return false

        val intent = pm.getLeanbackLaunchIntentForPackage(foundPkg)
            ?: pm.getLaunchIntentForPackage(foundPkg)
            ?: return false

        TvKeepAliveService.start(context)
        setControlTarget(TvMusicControlTarget.TV)
        // Reducir RAM antes de lanzar Spotify/YouTube Music para evitar que la TV cierre Kynectia
        try {
            coil.Coil.imageLoader(context.applicationContext).memoryCache?.clear()
        } catch (_: Exception) {}
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchApp(context: Context, option: TvMusicAppOption): Boolean {
        val pkg = option.installedPackage ?: return false
        return try {
            val pm = context.packageManager
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                TvKeepAliveService.start(context)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            } else false
        } catch (_: Exception) {
            false
        }
    }
}
