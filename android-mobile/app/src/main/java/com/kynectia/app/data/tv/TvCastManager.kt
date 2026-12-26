package com.kynectia.app.data.tv

import android.content.Context
import android.util.Log
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.local.ActiveSessionManager
import com.kynectia.app.data.local.CustomRoutinesStorage
import com.kynectia.app.data.model.ActiveWorkoutSessionData
import com.kynectia.app.data.model.TvLiveWorkoutPayload
import com.kynectia.app.data.model.TvRemoteLiveStateSnapshot
import com.kynectia.app.data.model.TvMediaControlRequest
import com.kynectia.app.data.model.TvMediaNowPlayingPayload
import com.kynectia.app.data.model.TvPairRequest
import com.kynectia.app.data.model.TvRemoteCommandItem
import com.kynectia.app.data.model.TvRotateRequest
import com.kynectia.app.data.model.TvThemeRequest
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.music.MusicControlManager
import com.kynectia.app.music.WorkoutKeepAliveService
import com.kynectia.app.theme.ThemeManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

object TvCastManager {
    private const val TAG = "TvCastManager"
    private const val PREFS_NAME = "kynectia_mobile_tv_prefs"
    private const val KEY_PAIRED_SESSION_ID = "paired_tv_session_id"
    private const val KEY_PAIRED_PIN = "paired_tv_pin"
    private const val KEY_PAIRED_ATHLETE_NAME = "paired_tv_athlete_name"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Canal conflated para enviar estados en orden estricto sin carreras ni paquetes obsoletos
    private val stateSendChannel = Channel<Pair<Context, TvLiveWorkoutPayload>>(Channel.CONFLATED)
    private val clientSequence = AtomicLong(0L)

    // Cliente OkHttp dedicado para SSE con lectura indefinida
    private val sseOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .writeTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    init {
        scope.launch {
            for ((ctx, payload) in stateSendChannel) {
                val sessionId = getEffectiveSessionId(ctx) ?: continue
                try {
                    ApiClient.getService(ctx).updateTvState(
                        payload.copy(
                            sessionId = sessionId,
                            controllerSource = "mobile"
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "No se pudo actualizar estado en servidor/TV: ${e.message}")
                }
            }
        }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var isAppInForeground: Boolean = true

    @Volatile
    private var mediaSyncJob: kotlinx.coroutines.Job? = null

    fun setAppInForeground(inForeground: Boolean) {
        isAppInForeground = inForeground
    }

    /**
     * Devuelve el sessionId efectivo para sincronización con Alexa / servidor:
     * - Si hay TV vinculada: usa el sessionId compartido de la TV (soporta Modo Monitor y Móvil solo).
     * - Si NO hay TV vinculada: usa una sesión virtual `mobile_user_<id>` para que Móvil + Alexa
     *   funcionen de manera totalmente independiente sin requerir TV emparejada.
     */
    fun getEffectiveSessionId(context: Context? = null): String? {
        val paired = _pairedSessionId.value
        if (_isTvConnected.value && !paired.isNullOrBlank()) {
            return paired
        }
        val ctx = context?.applicationContext ?: appContext ?: return null
        val sm = SessionManager.getInstance(ctx)
        if (!sm.isLoggedIn) return null
        val userId = sm.getUserProfile().id
        return if (userId > 0) "mobile_user_$userId" else null
    }

    private val _isTvConnected = MutableStateFlow(false)
    val isTvConnected: StateFlow<Boolean> = _isTvConnected.asStateFlow()

    private val _pairedSessionId = MutableStateFlow<String?>(null)
    val pairedSessionId: StateFlow<String?> = _pairedSessionId.asStateFlow()

    private val _pairedPin = MutableStateFlow<String?>(null)
    val pairedPin: StateFlow<String?> = _pairedPin.asStateFlow()

    private val _pairedAthleteName = MutableStateFlow<String?>(null)
    val pairedAthleteName: StateFlow<String?> = _pairedAthleteName.asStateFlow()

    private val _isConnecting = MutableStateFlow(false)
    val isConnecting: StateFlow<Boolean> = _isConnecting.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _pendingStartRoutineId = MutableStateFlow<Int?>(null)
    val pendingStartRoutineId: StateFlow<Int?> = _pendingStartRoutineId.asStateFlow()

    private val _pendingShowExerciseId = MutableStateFlow<Int?>(null)
    val pendingShowExerciseId: StateFlow<Int?> = _pendingShowExerciseId.asStateFlow()

    private val _pendingShowMuscleExercises = MutableStateFlow<String?>(null)
    val pendingShowMuscleExercises: StateFlow<String?> = _pendingShowMuscleExercises.asStateFlow()

    @Volatile
    private var lastAutoOpenedTvSessionId: Int? = null

    fun consumePendingStartRoutineId() {
        _pendingStartRoutineId.value = null
    }

    fun consumePendingShowExerciseId() {
        _pendingShowExerciseId.value = null
    }

    fun requestShowExercise(exerciseId: Int) {
        if (exerciseId > 0) {
            _pendingShowExerciseId.value = exerciseId
        }
    }

    fun consumePendingShowMuscleExercises() {
        _pendingShowMuscleExercises.value = null
    }

    fun requestShowMuscleExercises(muscleName: String) {
        val clean = muscleName.trim()
        if (clean.isNotBlank()) {
            _pendingShowMuscleExercises.value = clean
        }
    }

    /**
     * Sincroniza la sesión activa recibida del servidor (por polling o SSE) y,
     * si fue iniciada desde la TV vinculada, abre automáticamente la misma rutina en el móvil.
     */
    fun handleRemoteActiveSession(session: ActiveWorkoutSessionData?, context: Context? = null) {
        val targetCtx = context?.applicationContext ?: appContext
        if (targetCtx != null) {
            ActiveSessionManager.initialize(targetCtx)
        }
        ActiveSessionManager.syncFromBackend(session)

        if (session == null) {
            lastAutoOpenedTvSessionId = null
            return
        }

        val routineId = session.routine_id ?: -1
        val isFromTv = session.source.equals("tv", ignoreCase = true)
        if (isFromTv &&
            session.id > 0 &&
            routineId > 0 &&
            isAppInForeground &&
            !WorkoutKeepAliveService.pipState.value.isWorkoutActive &&
            lastAutoOpenedTvSessionId != session.id
        ) {
            lastAutoOpenedTvSessionId = session.id
            _pendingStartRoutineId.value = routineId
        }
    }

    /**
     * Obtiene el snapshot en vivo publicado por la TV vinculada para que el móvil
     * se sincronice con el ejercicio, serie, carga, reps, descanso y tiempo exactos.
     */
    suspend fun fetchRemoteTvLiveState(context: Context? = null): TvRemoteLiveStateSnapshot? {
        val targetCtx = context?.applicationContext ?: appContext ?: return null
        val sid = _pairedSessionId.value ?: return null
        if (!_isTvConnected.value || sid.isBlank()) return null
        return try {
            val res = ApiClient.getService(targetCtx).getTvSessionStatus(sid)
            if (res.success && res.data != null && res.data.isPaired) {
                val st = res.data.state
                if (st != null && !st.isFinished) st else null
            } else {
                null
            }
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 404) {
                handleStaleTvSession404(targetCtx, sid)
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun handleStaleTvSession404(context: Context?, deadSessionId: String) {
        if (_pairedSessionId.value == deadSessionId || deadSessionId.isNotBlank()) {
            Log.w(TAG, "Sesión TV inexistente en servidor (404): $deadSessionId. Deteniendo sondeo.")
            if (_pairedSessionId.value == deadSessionId) {
                clearSavedSession(context)
                _pairedSessionId.value = null
                _pairedPin.value = null
                _pairedAthleteName.value = null
                _isTvConnected.value = false
                lastAutoOpenedTvSessionId = null
            }
        }
    }

    fun initialize(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            restoreSavedTvSession(context.applicationContext)
            ensureGlobalMediaSyncStarted(context.applicationContext)
        }
    }

    private fun ensureGlobalMediaSyncStarted(context: Context) {
        if (mediaSyncJob?.isActive == true) return
        mediaSyncJob = scope.launch {
            var lastPollMs = 0L
            while (isActive) {
                val isLoggedIn = SessionManager.getInstance(context.applicationContext).isLoggedIn
                if (!isLoggedIn) {
                    delay(1500)
                    continue
                }
                try {
                    MusicControlManager.refreshState(context, publishToRemote = _isTvConnected.value)
                    val now = System.currentTimeMillis()
                    // Solo hacer polling de estado y comandos de inicio remoto mientras la app móvil
                    // esté en primer plano; así, si el móvil está cerrado/minimizado, Alexa envía
                    // las órdenes directamente a la TV autónoma sin interferencia.
                    val pollIntervalMs = if (WorkoutKeepAliveService.pipState.value.isWorkoutActive) 8000L else 5000L
                    if (isAppInForeground && now - lastPollMs >= pollIntervalMs) {
                        lastPollMs = now
                        val api = ApiClient.getService(context)
                        val pairedSid = _pairedSessionId.value
                        if (_isTvConnected.value && !pairedSid.isNullOrBlank()) {
                            try {
                                val status = api.getTvSessionStatus(pairedSid)
                                if (status.success && status.data != null) {
                                    handleRemoteActiveSession(status.data.activeSession, context)
                                    status.data.myRoutineIds?.let { ids ->
                                        TrainingRepository.applyRemoteMyRoutineIds(ids)
                                    }
                                    status.data.mediaState?.let { remoteMedia ->
                                        MusicControlManager.applyRemoteMediaState(remoteMedia)
                                    }
                                }
                            } catch (e: retrofit2.HttpException) {
                                if (e.code() == 404) {
                                    handleStaleTvSession404(context, pairedSid)
                                }
                            }
                        }
                        // Consumir comandos remotos (música e inicio remoto de rutina desde Alexa) solo cuando NO hay
                        // un entrenamiento activo (durante un entrenamiento los consume WorkoutPlayerViewModel por SSE)
                        val effectiveSid = getEffectiveSessionId(context)
                        if (!effectiveSid.isNullOrBlank() && !WorkoutKeepAliveService.pipState.value.isWorkoutActive) {
                            try {
                                val cmds = api.consumeTvCommands(effectiveSid)
                                if (cmds.success && cmds.data != null) {
                                    cmds.data.commands.forEach { cmd ->
                                        val raw = cmd.command.trim()
                                        when {
                                            raw.startsWith("START_ROUTINE:", ignoreCase = true) -> {
                                                val rId = raw.substringAfter(":").toIntOrNull()
                                                if (rId != null && rId > 0) {
                                                    _pendingStartRoutineId.value = rId
                                                }
                                            }
                                            raw.startsWith("SHOW_EXERCISE:", ignoreCase = true) -> {
                                                val exId = raw.substringAfter(":").toIntOrNull()
                                                if (exId != null && exId > 0) {
                                                    _pendingShowExerciseId.value = exId
                                                }
                                            }
                                            raw.startsWith("SHOW_MUSCLE_EXERCISES:", ignoreCase = true) -> {
                                                val muscle = raw.substringAfter(":").trim()
                                                if (muscle.isNotBlank()) {
                                                    _pendingShowMuscleExercises.value = muscle
                                                }
                                            }
                                            raw.equals("NUTRITION_REFRESH", ignoreCase = true) -> {
                                                TrainingRepository.bumpNutritionRefresh()
                                            }
                                            raw.equals("MEDIA_PLAY_PAUSE", ignoreCase = true) -> MusicControlManager.executeLocalAction(context, "PLAY_PAUSE")
                                            raw.equals("MEDIA_NEXT", ignoreCase = true) -> MusicControlManager.executeLocalAction(context, "NEXT")
                                            raw.equals("MEDIA_PREVIOUS", ignoreCase = true) -> MusicControlManager.executeLocalAction(context, "PREVIOUS")
                                            raw.equals("MEDIA_VOLUME_UP", ignoreCase = true) -> MusicControlManager.executeLocalAction(context, "VOLUME_UP")
                                            raw.equals("MEDIA_VOLUME_DOWN", ignoreCase = true) -> MusicControlManager.executeLocalAction(context, "VOLUME_DOWN")
                                        }
                                    }
                                }
                            } catch (e: retrofit2.HttpException) {
                                if (e.code() == 404 && effectiveSid == _pairedSessionId.value) {
                                    handleStaleTvSession404(context, effectiveSid)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
                delay(1500)
            }
        }
    }

    private fun restoreSavedTvSession(context: Context) {
        if (!SessionManager.getInstance(context.applicationContext).isLoggedIn) {
            return
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedSessionId = prefs.getString(KEY_PAIRED_SESSION_ID, null)
        val savedPin = prefs.getString(KEY_PAIRED_PIN, null)
        val savedAthleteName = prefs.getString(KEY_PAIRED_ATHLETE_NAME, null)

        if (!savedSessionId.isNullOrBlank()) {
            _pairedSessionId.value = savedSessionId
            _pairedPin.value = savedPin
            _pairedAthleteName.value = savedAthleteName
            _isTvConnected.value = true

            scope.launch {
                try {
                    val api = ApiClient.getService(context)
                    val response = api.getTvSessionStatus(savedSessionId)
                    if (response.success && response.data != null) {
                        val data = response.data
                        _pairedSessionId.value = data.sessionId
                        _pairedPin.value = data.pinCode
                        _pairedAthleteName.value = data.pairedAthleteName ?: savedAthleteName
                        _isTvConnected.value = true

                        if (!data.isPaired) {
                            val (resolvedName, email, userId) = resolveCurrentUserData(context, savedAthleteName)
                            val customRoutines = CustomRoutinesStorage(context.applicationContext).getAll()
                            api.pairWithTv(
                                TvPairRequest(
                                    sessionId = savedSessionId,
                                    pinCode = savedPin,
                                    athleteName = resolvedName,
                                    athleteEmail = email,
                                    athleteId = userId,
                                    userRoutines = customRoutines,
                                    themeMode = ThemeManager.getThemeKey()
                                )
                            )
                        } else {
                            // Asegurar que la TV adopte el tema actual del móvil al restaurar sesión
                            try {
                                api.syncTvTheme(savedSessionId, TvThemeRequest(ThemeManager.getThemeKey()))
                            } catch (_: Exception) {}
                        }
                        Log.i(TAG, "Sesión persistente de TV verificada y sincronizada: $savedSessionId")
                    } else {
                        val (resolvedName, email, userId) = resolveCurrentUserData(context, savedAthleteName)
                        val customRoutines = CustomRoutinesStorage(context.applicationContext).getAll()
                        api.pairWithTv(
                            TvPairRequest(
                                sessionId = savedSessionId,
                                pinCode = savedPin,
                                athleteName = resolvedName,
                                athleteEmail = email,
                                athleteId = userId,
                                userRoutines = customRoutines,
                                themeMode = ThemeManager.getThemeKey()
                            )
                        )
                    }
                } catch (e: retrofit2.HttpException) {
                    if (e.code() == 404) {
                        handleStaleTvSession404(context, savedSessionId)
                    } else {
                        Log.w(TAG, "Error HTTP restaurando sesión de TV (${e.code()}): ${e.message}")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Sincronizando sesión de TV en segundo plano: ${e.message}")
                    _pairedSessionId.value = savedSessionId
                    _pairedPin.value = savedPin
                    _pairedAthleteName.value = savedAthleteName
                    _isTvConnected.value = true
                }
            }
        }
    }

    private fun saveTvSession(context: Context, sessionId: String, pin: String, athleteName: String? = null) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PAIRED_SESSION_ID, sessionId)
            .putString(KEY_PAIRED_PIN, pin)
            .putString(KEY_PAIRED_ATHLETE_NAME, athleteName)
            .apply()
        _pairedAthleteName.value = athleteName
    }

    private fun clearSavedSession(context: Context?) {
        val ctx = context ?: appContext ?: return
        val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        _pairedAthleteName.value = null
    }

    private fun resolveCurrentUserData(context: Context, fallbackName: String?): Triple<String, String?, Int?> {
        val sessionManager = SessionManager.getInstance(context.applicationContext)
        val profile = sessionManager.getUserProfile()
        val name = if (!profile.fullName.isNullOrBlank()) {
            profile.fullName!!
        } else if (!profile.email.isNullOrBlank()) {
            profile.email.substringBefore("@").replace(".", " ").replaceFirstChar { it.uppercase() }
        } else if (!fallbackName.isNullOrBlank() && !fallbackName.equals("Atleta Kynectia", ignoreCase = true)) {
            fallbackName
        } else {
            "Usuario Kynectia"
        }
        return Triple(name, profile.email, profile.id)
    }

    suspend fun pairWithPin(context: Context, pin: String, athleteName: String): Boolean {
        initialize(context)
        if (_isTvConnected.value && !_pairedSessionId.value.isNullOrBlank()) {
            _errorMessage.value = "Ya tienes una pantalla TV vinculada. Cierra la sesión en la TV actual para poder vincular otra pantalla."
            return false
        }
        _isConnecting.value = true
        _errorMessage.value = null
        try {
            val (resolvedName, email, userId) = resolveCurrentUserData(context, athleteName)
            val customRoutines = CustomRoutinesStorage(context.applicationContext).getAll()

            val api = ApiClient.getService(context.applicationContext)
            val response = api.pairWithTv(
                TvPairRequest(
                    pinCode = pin.trim(),
                    athleteName = resolvedName,
                    athleteEmail = email,
                    athleteId = userId,
                    userRoutines = customRoutines,
                    themeMode = ThemeManager.getThemeKey()
                )
            )

            if (response.success && response.data != null) {
                val data = response.data
                _pairedSessionId.value = data.sessionId
                _pairedPin.value = data.pinCode
                _pairedAthleteName.value = data.pairedAthleteName ?: resolvedName
                _isTvConnected.value = true
                _isConnecting.value = false
                saveTvSession(context.applicationContext, data.sessionId, data.pinCode, data.pairedAthleteName ?: resolvedName)
                return true
            } else {
                _errorMessage.value = response.message ?: "Código PIN no válido o pantalla no encontrada"
                _isConnecting.value = false
                return false
            }
        } catch (e: Exception) {
            _errorMessage.value = "Error al conectar: ${e.localizedMessage}"
            _isConnecting.value = false
            return false
        }
    }

    suspend fun pairWithQrPayload(context: Context, payload: String, athleteName: String): Boolean {
        initialize(context)
        if (_isTvConnected.value && !_pairedSessionId.value.isNullOrBlank()) {
            _errorMessage.value = "Ya tienes una pantalla TV vinculada. Cierra la sesión en la TV actual para poder vincular otra pantalla."
            return false
        }
        _isConnecting.value = true
        _errorMessage.value = null
        try {
            var extractedPin: String? = null
            var extractedSessionId: String? = null

            if (payload.trim().startsWith("{")) {
                val json = JSONObject(payload)
                if (json.has("pinCode")) extractedPin = json.getString("pinCode")
                if (json.has("sessionId")) extractedSessionId = json.getString("sessionId")
            } else if (payload.contains("pin=")) {
                val parts = payload.substringAfter("?").split("&")
                for (p in parts) {
                    val kv = p.split("=")
                    if (kv.size == 2) {
                        if (kv[0] == "pin") extractedPin = kv[1]
                        if (kv[0] == "sessionId") extractedSessionId = kv[1]
                    }
                }
            } else if (payload.trim().length == 6 && payload.trim().all { it.isDigit() }) {
                extractedPin = payload.trim()
            }

            val (resolvedName, email, userId) = resolveCurrentUserData(context, athleteName)
            val customRoutines = CustomRoutinesStorage(context.applicationContext).getAll()

            val api = ApiClient.getService(context.applicationContext)
            val response = api.pairWithTv(
                TvPairRequest(
                    pinCode = extractedPin,
                    sessionId = extractedSessionId,
                    athleteName = resolvedName,
                    athleteEmail = email,
                    athleteId = userId,
                    userRoutines = customRoutines,
                    themeMode = ThemeManager.getThemeKey()
                )
            )

            if (response.success && response.data != null) {
                val data = response.data
                _pairedSessionId.value = data.sessionId
                _pairedPin.value = data.pinCode
                _pairedAthleteName.value = data.pairedAthleteName ?: resolvedName
                _isTvConnected.value = true
                _isConnecting.value = false
                saveTvSession(context.applicationContext, data.sessionId, data.pinCode, data.pairedAthleteName ?: resolvedName)
                return true
            } else {
                _errorMessage.value = response.message ?: "Código QR inválido o expirado"
                _isConnecting.value = false
                return false
            }
        } catch (e: Exception) {
            _errorMessage.value = "Error al procesar QR: ${e.localizedMessage}"
            _isConnecting.value = false
            return false
        }
    }

    fun broadcastWorkoutState(payload: TvLiveWorkoutPayload, context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = getEffectiveSessionId(targetContext) ?: return

        val sequenced = payload.copy(
            sessionId = sessionId,
            controllerSource = "mobile",
            clientSeq = clientSequence.incrementAndGet()
        )
        stateSendChannel.trySend(targetContext to sequenced)
    }

    /**
     * Limpia el entrenamiento activo en el servidor/TV conservando la vinculación de la cuenta.
     */
    fun resetWorkout(context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = getEffectiveSessionId(targetContext) ?: return

        // Vaciar cualquier estado pendiente en el canal antes de limpiar
        while (stateSendChannel.tryReceive().isSuccess) { /* drenar */ }
        clientSequence.set(0L)

        scope.launch {
            try {
                ApiClient.getService(targetContext).resetTvWorkout(sessionId)
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo limpiar entrenamiento en servidor/TV: ${e.message}")
            }
        }
    }

    fun disconnect(context: Context? = null) {
        val targetContext = context?.applicationContext ?: appContext
        val sessionId = _pairedSessionId.value
        clearSavedSession(targetContext)
        if (sessionId != null && targetContext != null) {
            scope.launch {
                try {
                    ApiClient.getService(targetContext).disconnectTv(sessionId)
                } catch (_: Exception) {}
            }
        }
        _isTvConnected.value = false
        _pairedSessionId.value = null
        _pairedPin.value = null
        _errorMessage.value = null
    }

    fun clearError() {
        _errorMessage.value = null
    }

    suspend fun consumePendingCommands(context: Context? = null): List<TvRemoteCommandItem> {
        val targetContext = context?.applicationContext ?: appContext ?: return emptyList()
        val sessionId = getEffectiveSessionId(targetContext) ?: return emptyList()

        return try {
            val response = ApiClient.getService(targetContext).consumeTvCommands(sessionId)
            if (response.success && response.data != null) {
                response.data.commands
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Escucha comandos remotos (control de TV o Amazon Alexa) en tiempo real mediante Server-Sent Events (SSE).
     * Funciona tanto con TV vinculada como en modo móvil independiente (`mobile_user_<id>`).
     */
    suspend fun streamCommands(
        context: Context,
        onCommand: suspend (TvRemoteCommandItem) -> Unit
    ) = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        while (currentCoroutineContext().isActive) {
            val sessionId = getEffectiveSessionId(ctx)
            if (sessionId.isNullOrBlank()) {
                delay(1000)
                continue
            }

            val baseUrl = SessionManager.getInstance(ctx).baseUrl.trimEnd('/')
            val url = "$baseUrl/tv/commands/stream/$sessionId"
            var call: okhttp3.Call? = null
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-cache")
                    .build()
                call = sseOkHttpClient.newCall(request)
                call.execute().use { response ->
                    if (!response.isSuccessful || response.body == null) {
                        delay(1500)
                        return@use
                    }
                    val reader = BufferedReader(InputStreamReader(response.body!!.byteStream()))
                    var eventName = ""
                    val dataBuilder = StringBuilder()
                    while (currentCoroutineContext().isActive) {
                        val line = reader.readLine() ?: break
                        when {
                            line.startsWith("event:") -> {
                                eventName = line.removePrefix("event:").trim()
                            }
                            line.startsWith("data:") -> {
                                if (dataBuilder.isNotEmpty()) dataBuilder.append('\n')
                                dataBuilder.append(line.removePrefix("data:").trim())
                            }
                            line.isBlank() -> {
                                if (eventName == "command" && dataBuilder.isNotEmpty()) {
                                    try {
                                        val json = JSONObject(dataBuilder.toString())
                                        val cmd = TvRemoteCommandItem(
                                            id = json.optString("id", ""),
                                            command = json.optString("command", ""),
                                            timestamp = json.optLong("timestamp", 0L)
                                        )
                                        if (cmd.command.startsWith("MEDIA_", ignoreCase = true)) {
                                            MusicControlManager.executeLocalAction(
                                                ctx,
                                                cmd.command.removePrefix("MEDIA_")
                                            )
                                        } else if (cmd.command.startsWith("SHOW_EXERCISE:", ignoreCase = true)) {
                                            val exId = cmd.command.substringAfter(":").toIntOrNull()
                                            if (exId != null && exId > 0) {
                                                _pendingShowExerciseId.value = exId
                                            }
                                        } else if (cmd.command.startsWith("SHOW_MUSCLE_EXERCISES:", ignoreCase = true)) {
                                            val muscle = cmd.command.substringAfter(":").trim()
                                            if (muscle.isNotBlank()) {
                                                _pendingShowMuscleExercises.value = muscle
                                            }
                                        } else if (cmd.command.equals("NUTRITION_REFRESH", ignoreCase = true)) {
                                            TrainingRepository.bumpNutritionRefresh()
                                        } else if (cmd.command.isNotBlank()) {
                                            onCommand(cmd)
                                        }
                                    } catch (e: Exception) {
                                        Log.w(TAG, "Error parseando comando SSE: ${e.message}")
                                    }
                                } else if (eventName == "active_session" && dataBuilder.isNotEmpty()) {
                                    try {
                                        val json = JSONObject(dataBuilder.toString())
                                        val activeObj = json.optJSONObject("activeSession")
                                        ActiveSessionManager.initialize(ctx)
                                        if (activeObj != null) {
                                            val parsed = ActiveWorkoutSessionData(
                                                id = activeObj.optInt("id", 0),
                                                user_id = activeObj.optInt("user_id", 0),
                                                routine_id = if (activeObj.isNull("routine_id")) null else activeObj.optInt("routine_id"),
                                                routine_name = activeObj.optString("routine_name", "Entrenamiento"),
                                                status = activeObj.optString("status", "in_progress"),
                                                started_at = if (activeObj.isNull("started_at")) null else activeObj.optString("started_at"),
                                                duration_seconds = activeObj.optInt("duration_seconds", 0),
                                                source = if (activeObj.isNull("source")) null else activeObj.optString("source"),
                                                notes = if (activeObj.isNull("notes")) null else activeObj.optString("notes")
                                            )
                                            handleRemoteActiveSession(if (parsed.id > 0) parsed else null, ctx)
                                        } else {
                                            handleRemoteActiveSession(null, ctx)
                                        }
                                    } catch (_: Exception) {}
                                } else if (eventName == "my_routines" && dataBuilder.isNotEmpty()) {
                                    try {
                                        val json = JSONObject(dataBuilder.toString())
                                        val myObj = json.optJSONObject("myRoutines")
                                        val arr = myObj?.optJSONArray("routineIds")
                                        if (arr != null) {
                                            val ids = (0 until arr.length()).map { i -> arr.getInt(i) }
                                            TrainingRepository.applyRemoteMyRoutineIds(ids)
                                        }
                                    } catch (_: Exception) {}
                                } else if (eventName == "media_state" && dataBuilder.isNotEmpty()) {
                                    try {
                                        val json = JSONObject(dataBuilder.toString())
                                        MusicControlManager.applyRemoteMediaState(
                                            TvMediaNowPlayingPayload(
                                                origin = json.optString("origin", "tv"),
                                                isPlaying = json.optBoolean("isPlaying", false),
                                                title = json.optString("title", "").ifBlank { null },
                                                artist = json.optString("artist", "").ifBlank { null },
                                                sourceAppName = json.optString("sourceAppName", "").ifBlank { null },
                                                artworkBase64 = json.optString("artworkBase64", "").ifBlank { null },
                                                artworkUrl = json.optString("artworkUrl", "").ifBlank { null },
                                                updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
                                            )
                                        )
                                    } catch (_: Exception) {}
                                }
                                eventName = ""
                                dataBuilder.setLength(0)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                call?.cancel()
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "SSE comandos reconectando: ${e.message}")
            }
            delay(1500)
        }
    }

    fun rotateTvScreen(context: Context? = null, orientation: String? = null) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = _pairedSessionId.value ?: return
        if (!_isTvConnected.value) return

        scope.launch {
            try {
                ApiClient.getService(targetContext).rotateTvScreen(
                    sessionId = sessionId,
                    body = TvRotateRequest(orientation = orientation)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error rotando pantalla de TV: ${e.message}")
            }
        }
    }

    fun syncThemeMode(context: Context? = null, themeMode: String = ThemeManager.getThemeKey()) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = _pairedSessionId.value ?: return
        if (!_isTvConnected.value) return

        scope.launch {
            try {
                ApiClient.getService(targetContext).syncTvTheme(
                    sessionId = sessionId,
                    body = TvThemeRequest(themeMode = themeMode)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error sincronizando tema con TV: ${e.message}")
            }
        }
    }

    fun sendTvMediaControl(context: Context? = null, action: String) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = _pairedSessionId.value ?: return
        if (!_isTvConnected.value) return

        scope.launch {
            try {
                ApiClient.getService(targetContext).sendTvMediaControl(
                    sessionId = sessionId,
                    body = TvMediaControlRequest(action = action)
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error enviando control musical a TV ($action): ${e.message}")
            }
        }
    }

    fun publishMediaState(context: Context? = null, payload: TvMediaNowPlayingPayload) {
        val targetContext = context?.applicationContext ?: appContext ?: return
        val sessionId = _pairedSessionId.value ?: return
        if (!_isTvConnected.value) return

        scope.launch {
            try {
                val res = ApiClient.getService(targetContext).publishMediaState(
                    sessionId = sessionId,
                    body = payload
                )
                if (res.success && res.data != null) {
                    MusicControlManager.applyRemoteMediaState(res.data)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Error sincronizando estado musical hacia TV: ${e.message}")
            }
        }
    }
}
