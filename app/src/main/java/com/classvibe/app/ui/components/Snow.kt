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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * ❄️ Realistic winter snow.
 *  • Depth: most flakes are tiny and faint (far away), a few are bigger, softer and faster (close),
 *    and a handful of tiny six-point crystals turn slowly as they fall.
 *  • Air: every flake flutters on its own rhythm and soft wind gusts push the whole snowfall.
 *  • Touch: swipe and the flakes near your finger are blown the way you swipe; a tap shakes some
 *    snow off the dock and cards.
 * Light on the battery: one Canvas, only the draw phase repeats (nothing recomposes), paused when
 * the app is in the background, off in battery saver or when phone animations are turned off.
 */
@Stable
class SnowState(val active: Boolean) {
    /** 0 … 1 – how much snow has piled up on the dock / cards (grows over ~60 s). */
    var level by mutableFloatStateOf(0f)
    internal var frame by mutableLongStateOf(0L)

    // Screen size in px (set by the overlay) – touches arrive in px, flakes live in 0…1.
    internal var widthPx = 1f
    internal var heightPx = 1f

    // Latest finger stroke, consumed by the next frame.
    internal var touchX = 0f
    internal var touchY = 0f
    internal var touchVx = 0f   // screen widths per second
    internal var touchVy = 0f   // screen heights per second
    internal var touchFresh = false

    fun shake() { level *= 0.55f }

    /** Finger moved by (dx, dy) px in [dtMs] at (x, y) px. */
    fun touch(x: Float, y: Float, dx: Float, dy: Float, dtMs: Long) {
        if (!active || dtMs <= 0) return
        val s = 1000f / dtMs.coerceAtLeast(8)
        touchX = x / widthPx; touchY = y / heightPx
        touchVx = (dx / widthPx * s).coerceIn(-4f, 4f)
        touchVy = (dy / heightPx * s).coerceIn(-4f, 4f)
        touchFresh = true
    }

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

/** The snow of the current screen (inactive when not provided). */
val LocalSnow = staticCompositionLocalOf { SnowState(false) }

private const val FLAKES = 150

/** Falling flakes over the whole screen. Doesn't take touches – it only watches them. */
@Composable
fun SnowOverlay(state: SnowState, modifier: Modifier = Modifier) {
    if (!state.active) return
    val f = remember { Flakes(FLAKES) }

    LaunchedEffect(state) {
        var last = 0L
        var t = 0f
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    t += dt
                    f.step(dt, t, state)
                    state.level = (state.level + dt / 60f).coerceAtMost(1f)
                }
                last = now
                state.frame = now
            }
        }
    }

    Canvas(modifier.fillMaxSize().onSizeChanged { state.widthPx = it.width.toFloat().coerceAtLeast(1f); state.heightPx = it.height.toFloat().coerceAtLeast(1f) }) {
        state.frame // read here → only this Canvas redraws each frame
        val px = density
        for (i in 0 until f.n) {
            val c = Offset(f.x[i] * size.width, f.y[i] * size.height)
            val r = f.r[i] * px
            val a = f.alpha[i]
            if (f.crystal[i]) {
                // Tiny six-point crystal, slowly turning.
                val arm = r * 2.2f
                for (k in 0 until 3) {
                    val ang = f.spin[i] + k * (PI.toFloat() / 3f)
                    val dx = cos(ang) * arm; val dy = sin(ang) * arm
                    drawLine(Color.White.copy(alpha = a), Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), strokeWidth = 0.7f * px, cap = StrokeCap.Round)
                }
            } else {
                // Soft flake: faint halo (depth-of-field blur for near flakes) + brighter core.
                if (f.depth[i] > 0.66f) drawCircle(Color.White.copy(alpha = a * 0.22f), radius = r * 2.1f, center = c)
                drawCircle(Color.White.copy(alpha = a * 0.55f), radius = r * 1.35f, center = c)
                drawCircle(Color.White.copy(alpha = a), radius = r * 0.8f, center = c)
            }
        }
    }
}

/** Flake data in plain arrays (no allocations per frame). */
private class Flakes(val n: Int) {
    val x = FloatArray(n) { Random.nextFloat() }
    val y = FloatArray(n) { Random.nextFloat() }
    /** 0 = far … 1 = near. Most flakes are far away (tiny, faint, slow) – that's what reads as "real". */
    val depth = FloatArray(n) { val u = Random.nextFloat(); u * u }
    val r = FloatArray(n) { i -> 0.45f + depth[i] * 2.1f + Random.nextFloat() * 0.35f }        // dp
    val alpha = FloatArray(n) { i -> 0.28f + depth[i] * 0.55f + Random.nextFloat() * 0.1f }
    val fall = FloatArray(n) { i -> 0.025f + depth[i] * 0.07f + Random.nextFloat() * 0.015f } // screen heights / s
    val phase = FloatArray(n) { Random.nextFloat() * 2f * PI.toFloat() }
    val freq = FloatArray(n) { 0.6f + Random.nextFloat() * 1.4f }
    val crystal = BooleanArray(n) { i -> depth[i] in 0.35f..0.8f && Random.nextFloat() < 0.12f }
    val spin = FloatArray(n) { Random.nextFloat() * PI.toFloat() }
    val spinSpeed = FloatArray(n) { (Random.nextFloat() - 0.5f) * 1.2f }
    val vx = FloatArray(n)       // extra sideways speed (wind from the finger), decays
    val vy = FloatArray(n)       // extra up/down speed, decays

    fun step(dt: Float, t: Float, s: SnowState) {
        // Soft, slowly changing wind with the odd gust (screen widths / s).
        val wind = 0.012f * sin(0.21f * t) + 0.008f * sin(0.57f * t + 1.3f) + 0.02f * gust(t)
        val touch = s.touchFresh
        val tx = s.touchX; val ty = s.touchY; val tvx = s.touchVx; val tvy = s.touchVy
        val aspect = s.heightPx / s.widthPx
        s.touchFresh = false
        val damp = (1f - dt * 1.6f).coerceIn(0f, 1f)
        for (i in 0 until n) {
            val d = depth[i]
            if (touch) {
                // Flakes near the finger are blown the way it moves (closer flakes react more).
                val dx = x[i] - tx; val dy = (y[i] - ty) * aspect
                val dist = sqrt(dx * dx + dy * dy)
                if (dist < 0.22f) {
                    val k = (1f - dist / 0.22f) * (0.35f + d * 0.65f)
                    vx[i] = (vx[i] + tvx * k * 0.55f).coerceIn(-1.5f, 1.5f)
                    vy[i] = (vy[i] + tvy * k * 0.55f).coerceIn(-1.2f, 1.2f)
                }
            }
            val flutter = sin(t * freq[i] + phase[i]) * (0.006f + d * 0.012f)
            x[i] += (wind * (0.4f + d) + flutter + vx[i]) * dt
            y[i] += (fall[i] + vy[i]) * dt
            vx[i] *= damp; vy[i] *= damp
            spin[i] += spinSpeed[i] * dt
            if (y[i] > 1.03f) { y[i] = -0.03f; x[i] = Random.nextFloat(); vx[i] = 0f; vy[i] = 0f }
            if (y[i] < -0.06f) y[i] = 1.02f
            if (x[i] < -0.03f) x[i] += 1.06f else if (x[i] > 1.03f) x[i] -= 1.06f
        }
    }

    /** 0 most of the time, a smooth bump every ~20 s. */
    private fun gust(t: Float): Float {
        val p = (t % 20f) / 20f
        return if (p > 0.8f) sin((p - 0.8f) / 0.2f * PI.toFloat()) else 0f
    }
}

/**
 * Snow piled on top of a card / the dock: an uneven drift (thicker in the middle, thin at the ends)
 * with a soft shadow underneath and a slightly blue-grey underside, growing with [SnowState.level].
 */
fun Modifier.snowCap(state: SnowState, inset: Dp = 14.dp): Modifier =
    if (!state.active) this else this.drawWithContent {
        drawContent()
        val lvl = state.level
        if (lvl < 0.03f) return@drawWithContent
        val left = inset.toPx()
        val right = size.width - inset.toPx()
        val width = right - left
        if (width <= 0f) return@drawWithContent
        val maxH = 2.dp.toPx() + 8.dp.toPx() * lvl
        val steps = (width / 3.dp.toPx()).toInt().coerceIn(12, 160)
        // Fixed per-size pseudo-random lumps, so the drift doesn't flicker between frames.
        val seed = (size.width.toInt() * 31 + size.height.toInt()) % 997
        fun lump(u: Float): Float {
            val bell = sin(u * PI.toFloat()).let { it * it }                    // thick middle, thin ends
            val n = 0.55f + 0.25f * sin(u * 23f + seed) + 0.2f * sin(u * 57f + seed * 0.3f)
            return maxH * (0.25f + 0.75f * bell) * n.coerceIn(0.35f, 1.1f)
        }
        val top = Path().apply {
            moveTo(left - 3.dp.toPx(), 1.5.dp.toPx())
            for (k in 0..steps) {
                val u = k / steps.toFloat()
                lineTo(left + u * width, -lump(u))
            }
            lineTo(right + 3.dp.toPx(), 1.5.dp.toPx())
            close()
        }
        // Soft shadow on the card just under the snow.
        drawRect(
            Brush.verticalGradient(listOf(Color(0x33000000), Color.Transparent), startY = 0f, endY = 5.dp.toPx()),
            topLeft = Offset(left, 0f), size = androidx.compose.ui.geometry.Size(width, 5.dp.toPx())
        )
        drawPath(
            top,
            Brush.verticalGradient(
                listOf(Color.White, Color(0xFFF2F6FB), Color(0xFFD9E3EE)),
                startY = -maxH, endY = 2.dp.toPx()
            )
        )
        drawPath(top, Color(0x1A5A6B80), style = Stroke(width = 0.6.dp.toPx()))
        // A few sparkles on the surface.
        for (k in 0 until (width / 40.dp.toPx()).toInt().coerceAtLeast(2)) {
            val u = ((k * 0.618f + seed * 0.01f) % 1f).let { if (it < 0) -it else it }
            drawCircle(Color.White, radius = 0.9.dp.toPx(), center = Offset(left + u * width, -lump(u) + 1.2.dp.toPx()), alpha = 0.9f * lvl)
        }
    }

