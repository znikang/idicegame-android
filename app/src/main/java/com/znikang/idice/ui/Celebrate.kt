package com.znikang.idice.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private val CONFETTI = listOf(
    Color(0xFFFAD159), Color(0xFFE3B54A), Color(0xFFDB333D), Color(0xFF33B86B), Color(0xFF4D8CFA), Color.White,
)

private class Piece(
    val x: Float, val vx: Float, val vy: Float, val rot: Float, val vr: Float,
    val w: Float, val h: Float, val delay: Float, val sway: Float, val color: Color, val round: Boolean,
)

/** Confetti: a burst from the top centre, or ([rain]) a curtain falling from the top edge. */
@Composable
fun Confetti(rain: Boolean = false, count: Int = 110, duration: Float = 4f) {
    val pieces = remember {
        List(count) {
            Piece(
                x = if (rain) Random.nextFloat() else Random.nextFloat() * 2 - 1,
                vx = Random.nextFloat() * 520 - 260,
                vy = if (rain) 120 + Random.nextFloat() * 140 else -(240 + Random.nextFloat() * 380),
                rot = Random.nextFloat() * 360, vr = Random.nextFloat() * 1080 - 540,
                w = 7 + Random.nextFloat() * 5, h = 10 + Random.nextFloat() * 6,
                delay = if (rain) Random.nextFloat() * duration * 0.5f else Random.nextFloat() * 0.15f,
                sway = Random.nextFloat() * 6, color = CONFETTI.random(), round = Random.nextInt(5) == 0,
            )
        }
    }
    var start by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(0L) }
    var done by remember { mutableStateOf(false) }
    val end = duration + if (rain) duration * 0.5f else 0.2f
    LaunchedEffect(Unit) {
        start = withFrameNanos { it }
        while (true) {
            now = withFrameNanos { it }
            if ((now - start) / 1e9f > end) { done = true; break }
        }
    }
    if (done) return
    Canvas(Modifier.fillMaxSize()) {
        val t = (now - start) / 1e9f
        val dp = density
        for (p in pieces) {
            val lt = t - p.delay
            if (lt <= 0 || lt >= duration) continue
            val x: Float; val y: Float
            if (rain) {
                x = p.x * size.width + sin(lt * 3 + p.sway) * 18 * dp
                y = -20 * dp + (p.vy * lt + 60 * lt * lt) * dp
            } else {
                x = size.width / 2 + (p.x * 40 + p.vx * lt) * dp
                y = size.height * 0.38f + (p.vy * lt + 0.5f * 650 * lt * lt) * dp   // pops up, then drifts down
            }
            if (y > size.height + 30 * dp) continue
            val fade = min(1f, (duration - lt) / 0.8f)
            val angle = p.rot + p.vr * lt
            val flutter = maxOf(0.2f, abs(cos(Math.toRadians(angle * 2.0).toFloat())))
            translate(x, y) {
                rotate(angle, pivot = Offset.Zero) {
                    val w = p.w * dp * flutter; val h = p.h * dp
                    val c = p.color.copy(alpha = fade)
                    if (p.round) drawOval(c, Offset(-w / 2, -h / 2), Size(w, h))
                    else drawRect(c, Offset(-w / 2, -h / 2), Size(w, h))
                }
            }
        }
    }
}
