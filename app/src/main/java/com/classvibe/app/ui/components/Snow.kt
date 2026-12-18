package com.classvibe.app.ui.components

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * ❄️ Winter snow: flakes fall over the app and a little snow piles up on top of the dock and cards.
 * Light on the battery: ~60 flakes drawn in one Canvas (only the draw phase repeats, nothing
 * recomposes), it stops when the app is in the background, and it's off in battery saver or
 * when the phone's animations are turned off.
 */
@Stable
class SnowState(val active: Boolean) {
    /** 0 … 1 – how much snow has piled up (grows over ~45 s, shaken off by taps). */
    var level by mutableFloatStateOf(0f)
    internal var frame by mutableLongStateOf(0L)

    fun shake() { level *= 0.55f }

    companion object {
        /** 1 Dec – 15 Jan. */
        fun inSeason(d: LocalDate): Boolean = d.monthValue == 12 || (d.monthValue == 1 && d.dayOfMonth <= 15)

        /** Off in battery saver and when the user has turned animations off (accessibility). */
        fun deviceAllows(context: Context): Boolean {
            val saver = runCatching { context.getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
            val scale = runCatching {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            }.getOrDefault(1f)
            return !saver && scale > 0f
        }
    }
}

/** The snow of the current screen (null-safe: inactive when not provided). */
val LocalSnow = staticCompositionLocalOf { SnowState(false) }

private const val FLAKES = 60

/** Falling flakes over the whole screen. Doesn't take touches. */
@Composable
fun SnowOverlay(state: SnowState, modifier: Modifier = Modifier) {
    if (!state.active) return
    // Positions as fractions of the screen, so rotation / resizing just works.
    val x = remember { FloatArray(FLAKES) { Random.nextFloat() } }
    val y = remember { FloatArray(FLAKES) { Random.nextFloat() } }
    val r = remember { FloatArray(FLAKES) { 1.2f + Random.nextFloat() * 2.6f } }        // radius in dp
    val speed = remember { FloatArray(FLAKES) { 0.035f + Random.nextFloat() * 0.06f } } // screen heights / s
    val sway = remember { FloatArray(FLAKES) { Random.nextFloat() * 2f * PI.toFloat() } }
    val alpha = remember { FloatArray(FLAKES) { 0.45f + Random.nextFloat() * 0.45f } }

    LaunchedEffect(state) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = ((t - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    for (i in 0 until FLAKES) {
                        // Bigger flakes are closer → fall a little faster.
                        y[i] += speed[i] * (0.7f + r[i] / 4f) * dt
                        sway[i] += dt * 1.3f
                        x[i] += sin(sway[i]) * 0.012f * dt
                        if (y[i] > 1.03f) { y[i] = -0.03f; x[i] = Random.nextFloat() }
                        if (x[i] < -0.02f) x[i] = 1.02f else if (x[i] > 1.02f) x[i] = -0.02f
                    }
                    state.level = (state.level + dt / 45f).coerceAtMost(1f)
                }
                last = t
                state.frame = t
            }
        }
    }

    Canvas(modifier.fillMaxSize()) {
        state.frame // read here → only this Canvas redraws each frame
        val px = density
        for (i in 0 until FLAKES) {
            drawCircle(
                color = Color.White.copy(alpha = alpha[i]),
                radius = r[i] * px,
                center = Offset(x[i] * size.width, y[i] * size.height)
            )
        }
    }
}

/**
 * A soft white snow cap along the top edge, growing with [SnowState.level].
 * [inset] keeps it off the rounded corners.
 */
fun Modifier.snowCap(state: SnowState, inset: Dp = 14.dp): Modifier =
    if (!state.active) this else this.drawWithContent {
        drawContent()
        val lvl = state.level
        if (lvl < 0.03f) return@drawWithContent
        val left = inset.toPx()
        val right = size.width - inset.toPx()
        if (right <= left) return@drawWithContent
        val base = 1.5.dp.toPx()                     // sits slightly over the edge
        val height = (2.dp.toPx() + 7.dp.toPx() * lvl)
        val bumps = ((right - left) / 26.dp.toPx()).toInt().coerceAtLeast(3)
        val step = (right - left) / bumps
        val path = Path().apply {
            moveTo(left - 4.dp.toPx(), base)
            lineTo(left, -height * 0.35f)
            for (b in 0 until bumps) {
                // Fixed pseudo-random bump heights (no flicker between frames).
                val h = height * (0.65f + 0.35f * ((sin(b * 12.9898f) * 43758.547f) % 1f).let { if (it < 0) -it else it })
                val x0 = left + b * step
                quadraticTo(x0 + step / 2, -h * 1.25f, x0 + step, -height * 0.45f)
            }
            lineTo(right + 4.dp.toPx(), base)
            close()
        }
        drawPath(path, Color.White.copy(alpha = 0.96f))
        drawPath(path, Color(0x22000000), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.8.dp.toPx()))
    }
