/* Copyright (C) 2026 dan1eIDT */
package com.dan1eidtj.mayas.core_ui.ui.components

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class ParticleKind { SNOW, RAIN, LEAVES, PETALS, FLOWERS, HEARTS, SPARKLES }

private class Particle(random: Random) {
    val x = random.nextFloat()
    val phase = random.nextFloat()
    val depth = random.nextFloat()
    val sway = random.nextFloat() * 6.28f
    val spin = random.nextFloat() * 2f - 1f
    val variant = random.nextInt(12)
}

private const val MAX_PARTICLES = 120
private const val FRAME_NANOS = 32_000_000L

private val leafColors = listOf(Color(0xFFE6A23C), Color(0xFFD9602B), Color(0xFFB8432F), Color(0xFFD8B02E))
private val petalColors = listOf(Color(0xFFFFB7CF), Color(0xFFFF91B7), Color(0xFFFFD1DF))
private val flowerColors = listOf(Color(0xFFFFFFFF), Color(0xFFFF8FB1), Color(0xFFB39DFF), Color(0xFF80C8FF))

private val maplePath = Path().apply {
    moveTo(0f, -1f); lineTo(0.22f, -0.42f); lineTo(0.72f, -0.62f); lineTo(0.55f, -0.08f)
    lineTo(1f, 0.08f); lineTo(0.42f, 0.38f); lineTo(0.5f, 0.72f); lineTo(0f, 0.55f)
    lineTo(-0.5f, 0.72f); lineTo(-0.42f, 0.38f); lineTo(-1f, 0.08f); lineTo(-0.55f, -0.08f)
    lineTo(-0.72f, -0.62f); lineTo(-0.22f, -0.42f); close()
}
private val leafPath = Path().apply {
    moveTo(0f, -1f); quadraticTo(0.85f, -0.25f, 0f, 1f); quadraticTo(-0.85f, -0.25f, 0f, -1f); close()
}
private val petalPath = Path().apply {
    moveTo(0f, 1f); cubicTo(-0.95f, 0.35f, -0.85f, -0.95f, -0.18f, -0.85f)
    lineTo(0f, -0.6f); lineTo(0.18f, -0.85f); cubicTo(0.85f, -0.95f, 0.95f, 0.35f, 0f, 1f); close()
}

@Composable
fun SeasonalEffectsOverlay(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings by remember { AtmosphereStore.state(context) }
    if (!settings.enabled) return

    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (!isForeground || !ValueAnimator.areAnimatorsEnabled()) return

    val kind = remember(settings.effect, isForeground) { particleKind(settings.effect) }
    val constrained = remember(isForeground) { isConstrainedDevice(context) }
    val base = when (kind) {
        ParticleKind.RAIN -> 70
        ParticleKind.SNOW -> 45
        ParticleKind.PETALS -> 22
        ParticleKind.LEAVES -> 16
        ParticleKind.FLOWERS -> 14
        ParticleKind.HEARTS, ParticleKind.SPARKLES -> 18
    }
    val count = (base * settings.intensity * if (constrained) 0.5f else 1f)
        .roundToInt().coerceIn(1, MAX_PARTICLES)
    val particles = remember(kind) {
        val random = Random(kind.ordinal * 7919 + 17)
        List(MAX_PARTICLES) { Particle(random) }
    }
    val speed by rememberUpdatedState(settings.speed)
    var time by remember(kind) { mutableFloatStateOf(0f) }
    LaunchedEffect(kind) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val delta = now - last
            if (delta >= FRAME_NANOS) {
                time += delta.coerceAtMost(100_000_000L) / 1_000_000_000f * speed
                last = now
            }
        }
    }
    val lightTheme = MayasTheme.Background.luminance() > 0.5f
    val snowColor = if (lightTheme) Color(0xFF8DB9DE) else Color.White
    val rainColor = if (lightTheme) Color(0xFF4F7FA8) else Color(0xFFA9D4F5)

    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val unit = density * settings.size
        val margin = 40f * density
        val travel = size.height + margin * 2f
        val t = time
        for (index in 0 until count) {
            val p = particles[index]
            val fall = when (kind) {
                ParticleKind.RAIN -> 520f + p.depth * 380f
                ParticleKind.SNOW -> 26f + p.depth * 42f
                ParticleKind.LEAVES -> 45f + p.depth * 35f
                ParticleKind.PETALS -> 24f + p.depth * 22f
                ParticleKind.FLOWERS -> 34f + p.depth * 26f
                ParticleKind.HEARTS, ParticleKind.SPARKLES -> 30f + p.depth * 30f
            } * density
            val y = (p.phase * travel + t * fall) % travel - margin
            val amplitude = when (kind) {
                ParticleKind.RAIN -> 0f
                ParticleKind.SNOW -> 8f + p.depth * 14f
                ParticleKind.LEAVES -> 34f
                ParticleKind.PETALS -> 24f
                else -> 14f
            } * density
            val wobble = sin(t * (0.6f + p.depth * 0.7f) + p.sway) + 0.35f * sin(t * 1.7f + p.sway * 2f)
            val slant = if (kind == ParticleKind.RAIN) y * 0.12f else 0f
            val x = (p.x * size.width + wobble * amplitude - slant).mod(size.width)
            val fade = if (y > size.height * 0.82f) 0.45f else 1f
            val alpha = (0.28f + p.depth * 0.27f) * fade
            val angle = p.sway * 57.3f + t * p.spin * 90f
            when (kind) {
                ParticleKind.SNOW -> drawSnow(Offset(x, y), (1.2f + p.depth * 3.3f) * unit, angle * 0.3f, snowColor.copy(alpha = alpha))
                ParticleKind.RAIN -> {
                    val length = (9f + p.depth * 13f) * unit
                    drawLine(
                        color = rainColor.copy(alpha = alpha * 0.75f),
                        start = Offset(x, y),
                        end = Offset(x - length * 0.12f, y + length),
                        strokeWidth = (0.6f + p.depth * 0.6f) * unit,
                        cap = StrokeCap.Round
                    )
                }
                ParticleKind.LEAVES -> {
                    val radius = (6f + p.depth * 5f) * unit
                    val path = if (p.variant % 2 == 0) maplePath else leafPath
                    drawShape(path, Offset(x, y), radius, angle, 0.55f + 0.45f * cos(t * 1.3f + p.sway), leafColors[p.variant % leafColors.size].copy(alpha = alpha + 0.12f))
                }
                ParticleKind.PETALS -> {
                    val radius = (4f + p.depth * 4f) * unit
                    drawShape(petalPath, Offset(x, y), radius, angle * 0.6f, 0.35f + 0.65f * cos(t + p.sway), petalColors[p.variant % petalColors.size].copy(alpha = alpha + 0.1f))
                }
                ParticleKind.FLOWERS -> drawFlower(Offset(x, y), (5f + p.depth * 4f) * unit, angle * 0.5f, p.variant, alpha + 0.12f)
                ParticleKind.HEARTS -> {
                    val radius = (2.2f + p.depth * 1.5f) * unit
                    val color = Color(0xFFFF6B9C).copy(alpha = alpha)
                    drawCircle(color, radius, Offset(x - radius * 0.75f, y))
                    drawCircle(color, radius, Offset(x + radius * 0.75f, y))
                    drawShape(leafPath, Offset(x, y + radius), radius * 1.3f, 0f, 1.3f, color)
                }
                ParticleKind.SPARKLES -> {
                    val radius = (2f + p.depth * 3f) * unit
                    val color = Color(0xFFFFD166).copy(alpha = alpha)
                    drawLine(color, Offset(x - radius, y), Offset(x + radius, y), strokeWidth = density)
                    drawLine(color, Offset(x, y - radius), Offset(x, y + radius), strokeWidth = density)
                }
            }
        }
    }
}

private fun DrawScope.drawShape(path: Path, center: Offset, radius: Float, degrees: Float, flip: Float, color: Color) {
    withTransform({
        translate(center.x, center.y)
        rotate(degrees, Offset.Zero)
        scale(radius * flip, radius, Offset.Zero)
    }) {
        drawPath(path, color)
    }
}

private fun DrawScope.drawSnow(center: Offset, radius: Float, degrees: Float, color: Color) {
    if (radius < 3f * density) {
        drawCircle(color, radius, center)
        return
    }
    withTransform({ rotate(degrees, center) }) {
        for (arm in 0 until 3) {
            val radians = arm * 1.0472f
            val delta = Offset(cos(radians) * radius * 1.4f, sin(radians) * radius * 1.4f)
            drawLine(color, center - delta, center + delta, strokeWidth = density, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawFlower(center: Offset, radius: Float, degrees: Float, variant: Int, alpha: Float) {
    val petals = if (variant % 3 == 0) 6 else 5
    val color = flowerColors[variant % flowerColors.size].copy(alpha = alpha)
    withTransform({ rotate(degrees, center) }) {
        for (petal in 0 until petals) {
            withTransform({ rotate(petal * 360f / petals, center) }) {
                if (variant % 2 == 0) {
                    drawCircle(color, radius * 0.45f, Offset(center.x, center.y - radius * 0.55f))
                } else {
                    drawOval(color, Offset(center.x - radius * 0.28f, center.y - radius), Size(radius * 0.56f, radius))
                }
            }
        }
        drawCircle(Color(0xFFFFC93C).copy(alpha = alpha), radius * 0.3f, center)
    }
}

private fun particleKind(effect: AtmosphereEffect): ParticleKind = when (effect) {
    AtmosphereEffect.SNOW -> ParticleKind.SNOW
    AtmosphereEffect.RAIN -> ParticleKind.RAIN
    AtmosphereEffect.LEAVES -> ParticleKind.LEAVES
    AtmosphereEffect.PETALS -> ParticleKind.PETALS
    AtmosphereEffect.FLOWERS -> ParticleKind.FLOWERS
    AtmosphereEffect.SEASONAL -> {
        val calendar = java.util.Calendar.getInstance()
        val seasonal = seasonalEffectForDate(
            calendar.get(java.util.Calendar.MONTH) + 1,
            calendar.get(java.util.Calendar.DAY_OF_MONTH)
        )
        ParticleKind.valueOf(seasonal.name)
    }
}

private fun isConstrainedDevice(context: Context): Boolean {
    val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return activity?.isLowRamDevice == true || power?.isPowerSaveMode == true
}
