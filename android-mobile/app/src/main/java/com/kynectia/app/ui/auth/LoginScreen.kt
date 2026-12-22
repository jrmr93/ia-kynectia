package com.kynectia.app.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.kynectia.app.data.repository.TrainingRepository
import com.kynectia.app.theme.*
import com.kynectia.app.ui.common.KynectiaBrandLogo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    repository: TrainingRepository,
    onLoginSuccess: (needsOnboarding: Boolean) -> Unit,
    onContinueOffline: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var isGoogleLoading by remember { mutableStateOf(false) }
    var googleClientId by remember { mutableStateOf("") }
    var googleConfigured by remember { mutableStateOf<Boolean?>(null) }

    var showDeveloperForm by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("carlos.mendoza@email.com") }
    var password by remember { mutableStateOf("Kynectia2026!") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val cfg = repository.fetchGoogleConfig()
        googleClientId = cfg?.webClientId ?: ""
        googleConfigured = cfg?.configured == true && googleClientId.isNotBlank()
    }

    fun startGoogleSignIn() {
        coroutineScope.launch {
            isGoogleLoading = true
            errorMessage = null

            var activeClientId = googleClientId
            if (activeClientId.isBlank()) {
                val cfg = repository.fetchGoogleConfig()
                activeClientId = cfg?.webClientId ?: ""
                googleClientId = activeClientId
                googleConfigured = cfg?.configured == true && activeClientId.isNotBlank()
            }

            if (activeClientId.isBlank()) {
                isGoogleLoading = false
                errorMessage =
                    "Google Sign-In aún no está configurado en el servidor. Añade el Client ID Web en Conexión Apps del panel web."
                return@launch
            }

            try {
                val credentialManager = CredentialManager.create(context)
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(activeClientId)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val response = credentialManager.getCredential(
                    context = context,
                    request = request
                )

                val credential = response.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                    val loginResult = repository.loginWithGoogle(googleCred.idToken)
                    loginResult.onSuccess { profile ->
                        val needsOnboarding =
                            !profile.isDeveloper &&
                                !profile.userType.equals("desarrollador", ignoreCase = true) &&
                                !profile.onboardingCompleted
                        onLoginSuccess(needsOnboarding)
                    }.onFailure { err ->
                        errorMessage = err.message ?: "No se pudo iniciar sesión con Google."
                    }
                } else {
                    errorMessage = "Credencial de Google no reconocida."
                }
            } catch (_: GetCredentialCancellationException) {
                // Cancelado por el usuario
            } catch (_: NoCredentialException) {
                errorMessage =
                    "No se encontraron cuentas de Google disponibles en este dispositivo. Agrega una cuenta Google en Ajustes del sistema."
            } catch (e: Exception) {
                errorMessage = "Error al conectar con Google: ${e.message ?: "intenta nuevamente"}."
            } finally {
                isGoogleLoading = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            KynectiaBrandLogo(
                size = 72.dp,
                showText = true,
                showTagline = true,
                horizontal = false
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Regístrate o inicia sesión con tu cuenta de Google para entrenar y sincronizar tu progreso en tiempo real.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Tarjeta principal de acceso con Google
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Acceso Atletas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    Button(
                        onClick = { startGoogleSignIn() },
                        enabled = !isGoogleLoading && !isLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF1F2937)
                        )
                    ) {
                        if (isGoogleLoading) {
                            CircularProgressIndicator(
                                color = Color(0xFF1F2937),
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = Color(0xFF4285F4),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "CONTINUAR CON GOOGLE",
                                fontFamily = Exo2,
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }

                    if (googleConfigured == false) {
                        Text(
                            text = "Falta configurar el Client ID Web de Google en Conexión Apps del panel web.",
                            fontSize = 11.sp,
                            color = KynectiaOrange,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        Text(
                            text = "Sin contraseñas ni códigos: tu cuenta nueva se crea automáticamente y luego configuras tu estado físico y objetivos.",
                            fontSize = 11.sp,
                            color = TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (errorMessage != null) {
                        Surface(
                            color = Color(0x33EF4444),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage!!,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFB4A1)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Acceso exclusivo para Desarrolladores / Admin (creados desde el panel web)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    TextButton(
                        onClick = { showDeveloperForm = !showDeveloperForm },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = if (showDeveloperForm) Icons.Default.ExpandLess else Icons.Default.Code,
                            contentDescription = null,
                            tint = CianTech,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Acceso Desarrollador / Administrador",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = CianTech
                        )
                    }

                    AnimatedVisibility(visible = showDeveloperForm) {
                        Column(
                            modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Exclusivo para cuentas creadas desde el panel web de administración.",
                                fontSize = 11.sp,
                                color = TextMuted
                            )

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it; errorMessage = null },
                                label = { Text("Correo Electrónico") },
                                leadingIcon = { Icon(Icons.Default.Email, contentDescription = null, tint = TextSecondary) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = KynectiaLime,
                                    unfocusedBorderColor = DarkBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it; errorMessage = null },
                                label = { Text("Contraseña") },
                                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, tint = TextSecondary) },
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (passwordVisible) "Ocultar" else "Mostrar",
                                            tint = TextSecondary
                                        )
                                    }
                                },
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = KynectiaLime,
                                    unfocusedBorderColor = DarkBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                )
                            )

                            Button(
                                onClick = {
                                    if (email.isBlank() || password.isBlank()) {
                                        errorMessage = "Por favor ingresa tu correo y contraseña."
                                        return@Button
                                    }
                                    isLoading = true
                                    errorMessage = null
                                    coroutineScope.launch {
                                        val success = repository.login(email.trim(), password)
                                        isLoading = false
                                        if (success) {
                                            onLoginSuccess(false)
                                        } else {
                                            errorMessage =
                                                "No se pudo iniciar sesión. Verifica que sea una cuenta Desarrollador o Administrador."
                                        }
                                    }
                                },
                                enabled = !isLoading && !isGoogleLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AzulElectrico,
                                    contentColor = Blanco
                                ),
                                shape = RoundedCornerShape(24.dp)
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(color = Blanco, modifier = Modifier.size(20.dp))
                                } else {
                                    Text(
                                        text = "INGRESAR",
                                        fontFamily = Exo2,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 14.sp
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                SuggestionChip(
                                    onClick = {
                                        email = "carlos.mendoza@email.com"
                                        password = "Kynectia2026!"
                                    },
                                    label = { Text("Dev Carlos", fontSize = 11.sp, color = KynectiaLime) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkSurfaceVariant),
                                    border = null
                                )
                                SuggestionChip(
                                    onClick = {
                                        email = "admin@kynectia.com"
                                        password = "AdminKynectia2026!"
                                    },
                                    label = { Text("Admin General", fontSize = 11.sp, color = KynectiaOrange) },
                                    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkSurfaceVariant),
                                    border = null
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            TextButton(
                onClick = onContinueOffline,
                colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
            ) {
                Text("Continuar en Modo Sin Conexión / Invitado", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
