package com.kynectia.app.data.tv

import android.content.Context
import android.util.Log
import com.kynectia.app.data.api.ApiClient
import com.kynectia.app.data.api.SessionManager
import com.kynectia.app.data.local.CustomRoutinesStorage
import com.kynectia.app.data.model.TvLiveWorkoutPayload
import com.kynectia.app.data.model.TvPairRequest
import com.kynectia.app.data.model.TvRotateRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

object TvCastManager {
    private const val TAG = "TvCastManager"
    private const val PREFS_NAME = "kynectia_mobile_tv_prefs"
    private const val KEY_PAIRED_SESSION_ID = "paired_tv_session_id"
    private const val KEY_PAIRED_PIN = "paired_tv_pin"
    private const val KEY_PAIRED_ATHLETE_NAME = "paired_tv_athlete_name"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var appContext: Context? = null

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

    fun initialize(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            restoreSavedTvSession(context.applicationContext)
        }
    }

    private fun restoreSavedTvSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedSessionId = prefs.getString(KEY_PAIRED_SESSION_ID, null)
        val savedPin = prefs.getString(KEY_PAIRED_PIN, null)
        val savedAthleteName = prefs.getString(KEY_PAIRED_ATHLETE_NAME, null)

        if (!savedSessionId.isNullOrBlank()) {
            // Mantener inmediatamente el estado vinculado guardado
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

                        // Si por algún motivo el servidor no la tiene marcada como paired, la aseguramos con nuestros datos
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
                                    userRoutines = customRoutines
                                )
                            )
                        }
                        Log.i(TAG, "Sesión persistente de TV verificada y sincronizada: $savedSessionId")
                    } else {
                        // Reasegurar la vinculación en el backend
                        val (resolvedName, email, userId) = resolveCurrentUserData(context, savedAthleteName)
                        val customRoutines = CustomRoutinesStorage(context.applicationContext).getAll()
                        api.pairWithTv(
                            TvPairRequest(
                                sessionId = savedSessionId,
                                pinCode = savedPin,
                                athleteName = resolvedName,
                                athleteEmail = email,
                                athleteId = userId,
                                userRoutines = customRoutines
                            )
                        )
                    }
                } catch (e: Exception) {
                    // Mantener la sesión activa localmente. NUNCA auto-desvincular salvo acción manual del usuario.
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
                    userRoutines = customRoutines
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

            // Si es JSON
            if (payload.trim().startsWith("{")) {
                val json = JSONObject(payload)
                if (json.has("pinCode")) extractedPin = json.getString("pinCode")
                if (json.has("sessionId")) extractedSessionId = json.getString("sessionId")
            } else if (payload.contains("pin=")) {

                // Si es URL o querystring kynectia://tv-pair?sessionId=...&pin=...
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
                    userRoutines = customRoutines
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
        val sessionId = _pairedSessionId.value ?: return
        if (!_isTvConnected.value) return

        scope.launch {
            try {
                ApiClient.getService(targetContext).updateTvState(payload.copy(sessionId = sessionId))
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo actualizar estado en TV: ${e.message}")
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

    suspend fun consumePendingCommands(context: Context? = null): List<com.kynectia.app.data.model.TvRemoteCommandItem> {
        val targetContext = context?.applicationContext ?: appContext ?: return emptyList()
        val sessionId = _pairedSessionId.value ?: return emptyList()
        if (!_isTvConnected.value) return emptyList()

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
}
