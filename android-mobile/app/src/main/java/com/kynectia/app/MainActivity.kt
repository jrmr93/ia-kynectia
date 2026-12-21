package com.kynectia.app

import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kynectia.app.data.tv.TvCastManager
import com.kynectia.app.music.ActiveWorkoutPipState
import com.kynectia.app.music.MusicControlManager
import com.kynectia.app.music.WorkoutKeepAliveService
import com.kynectia.app.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val isInPipModeFlow = MutableStateFlow(false)
    private var screenReceiverRegistered = false

    private val screenWakeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> MusicControlManager.onScreenTurnedOff()
                Intent.ACTION_SCREEN_ON -> MusicControlManager.onScreenTurnedOn(applicationContext)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager.init(applicationContext)
        TvCastManager.initialize(applicationContext)
        MusicControlManager.initAndAutoResumeIfEnabled(applicationContext)

        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenWakeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenWakeReceiver, filter)
            }
            screenReceiverRegistered = true
        } catch (_: Exception) {}

        enableEdgeToEdge()
        setContent {
            KynectiaTheme {
                val inPip by isInPipModeFlow.collectAsState()
                val pipState by WorkoutKeepAliveService.pipState.collectAsState()

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (inPip) {
                        KynectiaPipMiniView(state = pipState)
                    } else {
                        MainNavigation()
                    }
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val requestedForMusic = WorkoutKeepAliveService.consumePendingPipRequest()
        val workoutActive = WorkoutKeepAliveService.pipState.value.isWorkoutActive
        if (requestedForMusic || workoutActive) {
            enterKynectiaPip()
        }
    }

    private fun enterKynectiaPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        try {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        } catch (_: Exception) {}
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeFlow.value = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        TvCastManager.setAppInForeground(true)
        MusicControlManager.onAppForegrounded(applicationContext)
    }

    override fun onStop() {
        TvCastManager.setAppInForeground(false)
        MusicControlManager.onAppBackgrounded()
        super.onStop()
    }

    override fun onDestroy() {
        if (screenReceiverRegistered) {
            try { unregisterReceiver(screenWakeReceiver) } catch (_: Exception) {}
            screenReceiverRegistered = false
        }
        if (isFinishing) {
            WorkoutKeepAliveService.stop(applicationContext)
        }
        super.onDestroy()
    }
}

@Composable
private fun KynectiaPipMiniView(state: ActiveWorkoutPipState) {
    val elapsedM = state.elapsedSeconds / 60
    val elapsedS = state.elapsedSeconds % 60
    val elapsedStr = String.format(Locale.US, "%02d:%02d", elapsedM, elapsedS)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (state.isWorkoutActive && state.isResting) {
            val safeTotal = maxOf(1, state.restTotalSeconds)
            val progress = (state.restRemainingSeconds.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
            val restStr = String.format(
                Locale.US,
                "%02d:%02d",
                state.restRemainingSeconds / 60,
                state.restRemainingSeconds % 60
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.size(64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        val r = (size.minDimension - stroke) / 2f
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(
                            color = DarkSurfaceVariant,
                            radius = r,
                            center = c,
                            style = Stroke(width = stroke)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(listOf(KynectiaBlue, CianTech, KynectiaBlue)),
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            topLeft = Offset(c.x - r, c.y - r),
                            size = Size(r * 2f, r * 2f),
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = restStr,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = TextPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.HourglassBottom, contentDescription = null, tint = CianTech, modifier = Modifier.size(12.dp))
                        Text("DESCANSO", fontSize = 9.sp, fontWeight = FontWeight.Black, color = CianTech)
                    }
                    Text(
                        text = "Serie ${state.currentSetNumber}/${state.totalSets}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "Total $elapsedStr",
                        fontSize = 10.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Default.FitnessCenter, contentDescription = null, tint = CianTech, modifier = Modifier.size(14.dp))
                        Text("KYNECTIA", fontSize = 10.sp, fontWeight = FontWeight.Black, color = CianTech)
                    }
                    if (state.isWorkoutActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = KynectiaBlue.copy(alpha = 0.25f)
                        ) {
                            Text(
                                text = elapsedStr,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (state.isWorkoutActive) state.exerciseName.ifBlank { state.routineName } else "Entrenamiento listo",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (state.isWorkoutActive) {
                            "Serie ${state.currentSetNumber} de ${state.totalSets} • Toca para volver"
                        } else {
                            "Toca para regresar a Kynectia"
                        },
                        fontSize = 9.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
