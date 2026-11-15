/* Copyright (C) 2026 ProjectIDT */
package com.dan1eidtj.mayas.core_ui.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dan1eidtj.mayas.core.ui.theme.*
import com.dan1eidtj.mayas.ui.R
import kotlinx.coroutines.delay
import java.util.Calendar

@Composable
fun SplashScreen() {
    val day8MarchText = stringResource(R.string.event_8_march)
    val dan1eYtBdayText = stringResource(R.string.event_dan1eyt_bday)
    val dan1eBdayText = stringResource(R.string.event_dan1e_bday)
    val victoryDayText = stringResource(R.string.event_victory_day)
    val summerText = stringResource(R.string.event_summer)
    val newYearText = stringResource(R.string.event_new_year)
    val xDayText = stringResource(R.string.event_x_day)
    val tryTgText = stringResource(R.string.event_try_tg)
    val themeAccent = MayasTheme.Accent

    val eventData = remember(
        day8MarchText,
        dan1eYtBdayText,
        dan1eBdayText,
        victoryDayText,
        summerText,
        newYearText,
        xDayText,
        tryTgText,
        themeAccent
    ) {
        val calendar = Calendar.getInstance()
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val month = calendar.get(Calendar.MONTH) + 1

        when {
            day == 26 && month == 5 -> dan1eYtBdayText to Color(0xFFFF0000)
            day == 14 && month == 2 -> dan1eBdayText to Color(0xFFFF4081)
            day == 9 && month == 5 -> victoryDayText to Color(0xFFFF9C06)
            day == 1 && month == 6 -> summerText to Color(0xFF00FFC2)
            day == 8 && month == 3 -> day8MarchText to Color(0xFFFF4081)
            day == 31 && month == 12 -> newYearText to Color(0xFF00B1FF)
            day == 30 && month == 7 -> xDayText to Color(0xFF00FF19)
            else -> tryTgText to themeAccent
        }
    }

    val eventText = eventData.first
    val accentColor = eventData.second


    val logoColor = MayasTheme.IconPrimary

    val infinite = rememberInfiniteTransition(label = "cyber")

    val neonIntensity by infinite.animateFloat(
        initialValue = 0.7f, targetValue = 1.2f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse)
    )

    val logoProgress = remember { Animatable(0f) }
    val appearanceProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        logoProgress.animateTo(
            1f,
            animationSpec = tween(750, easing = CubicBezierEasing(0.17f, 1.6f, 0.3f, 1f))
        )
        appearanceProgress.animateTo(1f, animationSpec = tween(500, easing = LinearEasing))
    }

    var typedText by remember { mutableStateOf("") }
    LaunchedEffect(eventText) {
        delay(950)
        eventText.forEachIndexed { index, _ ->
            typedText = eventText.take(index + 1)
            delay(60)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MayasTheme.Background),
        contentAlignment = Alignment.Center
    ) {

        StaticParticles(accentColor)

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .graphicsLayer {
                    alpha = logoProgress.value.coerceIn(0f, 1f)
                }
        ) {

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(160.dp)
            ) {


                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(24.dp * neonIntensity)
                        .graphicsLayer {
                            val s = logoTransform(logoProgress.value)
                            scaleX = s.scale
                            scaleY = s.scale
                            translationX = s.translationX
                            translationY = s.translationY
                            rotationZ = s.rotation
                        }
                )


                Image(
                    painter = painterResource(R.drawable.ic_logo),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(logoColor),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val s = logoTransform(logoProgress.value)
                            scaleX = s.scale
                            scaleY = s.scale
                            translationX = s.translationX
                            translationY = s.translationY
                            rotationZ = s.rotation
                        }
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                stringResource(R.string.app_name_caps_splash),
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = 12.sp,
                color = MayasTheme.TextPrimary,
                modifier = Modifier.graphicsLayer { alpha = appearanceProgress.value }
            )

            Spacer(Modifier.height(16.dp))

            Box(contentAlignment = Alignment.CenterStart) {
                Text(
                    text = typedText,
                    color = MayasTheme.TextSecondary,
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 50.dp)
                .width(150.dp)
                .height(1.dp)
                .background(MayasTheme.Divider.copy(alpha = 0.85f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(appearanceProgress.value)
                    .background(accentColor)
            )
        }
    }
}

private data class LogoTransform(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val rotation: Float
)

private fun logoTransform(progress: Float): LogoTransform {
    val p = progress.coerceIn(0f, 1f)
    return LogoTransform(
        scale = 0.5f + p * 0.5f,
        translationX = (1f - p) * 140f,
        translationY = (1f - p) * -160f,
        rotation = (1f - p) * -35f
    )
}

@Composable
fun StaticParticles(color: Color) {
    val infinite = rememberInfiniteTransition(label = "particles")
    val twinkle by infinite.animateFloat(
        initialValue = 0.1f, targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(2000, easing = FastOutSlowInEasing), RepeatMode.Reverse)
    )
    val particles = remember { List(20) { Offset((0..1000).random().toFloat(), (0..2000).random().toFloat()) } }
    Canvas(modifier = Modifier.fillMaxSize().alpha(twinkle)) {
        particles.forEach { offset ->
            drawCircle(
                color = color,
                radius = (1..3).random().dp.toPx(),
                center = Offset(size.width * (offset.x / 1000f), size.height * (offset.y / 2000f))
            )
        }
    }
}
