package com.znikang.idice.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** One die face drawn with pips. [selected] marks it for re-roll. */
@Composable
fun Die(
    value: Int,
    size: Int = 56,
    selected: Boolean = false,
    enabled: Boolean = false,
    taken: Boolean = false,
    onClick: () -> Unit = {},
) {
    val accent = MaterialTheme.colorScheme.primary
    val face = when {
        selected -> accent.copy(alpha = 0.16f)
        taken -> Color(0xFFEAEAEA)
        else -> Color.White
    }
    val pip = when {
        taken -> Color(0xFF8C8C8C)
        selected -> accent
        else -> Color(0xFF1C2333)
    }
    val shape = RoundedCornerShape((size * 0.22f).dp)
    Canvas(
        modifier = Modifier
            .size(size.dp)
            .shadow(if (taken) 1.dp else 3.dp, shape)
            .clip(shape)
            .border(if (selected) 3.dp else 1.dp, if (selected) accent else Color(0x22000000), shape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        drawRect(face)
        if (value !in 1..6) return@Canvas
        val s = this.size.minDimension
        val r = s * 0.085f
        val a = s * 0.26f  // offset from centre to edge columns/rows
        val c = s / 2f
        fun dot(dx: Float, dy: Float) = drawCircle(pip, r, Offset(c + dx, c + dy))
        val L = -a; val R = a; val M = 0f
        when (value) {
            1 -> dot(M, M)
            2 -> { dot(L, L); dot(R, R) }
            3 -> { dot(L, L); dot(M, M); dot(R, R) }
            4 -> { dot(L, L); dot(R, L); dot(L, R); dot(R, R) }
            5 -> { dot(L, L); dot(R, L); dot(M, M); dot(L, R); dot(R, R) }
            6 -> { dot(L, L); dot(R, L); dot(L, M); dot(R, M); dot(L, R); dot(R, R) }
        }
    }
}

/**
 * A [Die] that tumbles like a real cube whenever [value] changes: it lifts off, flips around
 * the X/Y axes (the face swaps while it is edge-on), slows down, drops and squashes on landing.
 * [delayMs] staggers a row of dice; taken dice never animate.
 */
@Composable
fun AnimatedDie(
    value: Int,
    size: Int = 56,
    selected: Boolean = false,
    enabled: Boolean = false,
    taken: Boolean = false,
    animateOnAppear: Boolean = true,
    delayMs: Int = 0,
    haptic: Boolean = false,
    onClick: () -> Unit = {},
) {
    var shown by remember { mutableStateOf(value) }
    val rx = remember { Animatable(0f) }
    val ry = remember { Animatable(0f) }
    val rz = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }      // 0 = on the table, 1 = top of the throw
    val squash = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    val sizePx = with(density) { size.dp.toPx() }
    val feedback = LocalHapticFeedback.current

    LaunchedEffect(value) {
        val skip = taken || value !in 1..6 || (first && !animateOnAppear)
        first = false
        if (skip) { shown = value; return@LaunchedEffect }
        rx.snapTo(0f); ry.snapTo(0f); squash.snapTo(1f)
        delay(delayMs.toLong())
        val flips = listOf(70, 80, 95, 115, 145, 190)   // each flip slower than the last
        val total = flips.sum()
        val dir = if (Random.nextBoolean()) 1f else -1f
        launch {
            rz.snapTo(dir * 24f)
            rz.animateTo(0f, tween(total, easing = LinearOutSlowInEasing))
        }
        val liftJob = launch {
            lift.animateTo(1f, tween(170, easing = LinearOutSlowInEasing))
            lift.animateTo(0.85f, tween(total - 370, easing = LinearEasing))
            lift.animateTo(0f, tween(200, easing = FastOutLinearInEasing))
        }
        for ((n, d) in flips.withIndex()) {
            val axis = if (n % 2 == 0) rx else ry
            axis.animateTo(90f, tween(d / 2, easing = LinearEasing))
            shown = if (n == flips.lastIndex) value else Random.nextInt(1, 7)
            axis.snapTo(-90f)
            axis.animateTo(0f, tween(d / 2, easing = LinearEasing))
        }
        liftJob.join()
        if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        squash.animateTo(0.84f, tween(60))
        squash.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    }

    Box(
        Modifier.size(size.dp).drawBehind {
            val l = lift.value
            if (l > 0.01f) {   // ground shadow shrinks and fades as the die rises
                val ow = this.size.width * (0.85f - 0.3f * l)
                val oh = this.size.height * 0.16f
                drawOval(
                    Color.Black.copy(alpha = 0.22f * (1f - 0.6f * l)),
                    topLeft = Offset((this.size.width - ow) / 2f, this.size.height - oh * 0.4f),
                    size = Size(ow, oh),
                )
            }
        }
    ) {
        Box(
            Modifier.graphicsLayer {
                cameraDistance = 12f * this.density
                rotationX = rx.value
                rotationY = ry.value
                rotationZ = rz.value
                translationY = -lift.value * sizePx * 0.55f
                val near = 1f + 0.12f * lift.value
                scaleX = (2f - squash.value) * near
                scaleY = squash.value * near
            }
        ) {
            Die(shown, size, selected, enabled, taken, onClick)
        }
    }
}
