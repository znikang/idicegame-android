package com.znikang.idice.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
 * A [Die] that tumbles whenever [value] changes: it jumps up, spins, flashes through
 * random faces, then drops and settles on the real value with a little bounce. Held dice
 * (value unchanged) stay put, so only the dice you re-rolled animate.
 */
@Composable
fun AnimatedDie(
    value: Int,
    size: Int = 56,
    selected: Boolean = false,
    enabled: Boolean = false,
    taken: Boolean = false,
    animateOnAppear: Boolean = true,
    onClick: () -> Unit = {},
) {
    var shown by remember { mutableStateOf(value) }
    val rot = remember { Animatable(0f) }
    val bob = remember { Animatable(0f) }
    val squash = remember { Animatable(1f) }
    val spin = remember { if (Random.nextBoolean()) 1f else -1f }
    var first by remember { mutableStateOf(true) }

    androidx.compose.runtime.LaunchedEffect(value) {
        shown = value
        if (taken || (first && !animateOnAppear)) { first = false; return@LaunchedEffect }
        first = false
        val tumble = 620                  // total ms of flashing faces
        val ticks = 11
        val faceJob = launch {
            repeat(ticks) {
                shown = Random.nextInt(1, 7)
                delay((tumble / ticks).toLong())
            }
            shown = value
        }
        // jump up + spin, then fall and bounce
        launch {
            rot.snapTo(0f)
            rot.animateTo(spin * 34f, tween(150))
            rot.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
        }
        launch {
            bob.snapTo(0f)
            bob.animateTo(-size * 0.42f, tween(150))
            bob.animateTo(0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMedium))
        }
        launch {
            squash.snapTo(1f)
            delay(150)
            squash.animateTo(0.82f, tween(70))     // impact squash on landing
            squash.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
        }
        faceJob.join()
    }

    Box(
        Modifier.graphicsLayer {
            rotationZ = rot.value
            translationY = bob.value
            scaleX = 2f - squash.value       // widen as it flattens
            scaleY = squash.value
        }
    ) {
        Die(shown, size, selected, enabled, taken, onClick)
    }
}
