package com.znikang.idice.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** One die face drawn with pips. [selected] marks it for re-roll. */
@Composable
fun Die(
    value: Int,
    size: Int = 56,
    selected: Boolean = false,
    enabled: Boolean = false,
    onClick: () -> Unit = {},
) {
    val accent = MaterialTheme.colorScheme.primary
    val face = if (selected) accent.copy(alpha = 0.16f) else Color.White
    val pip = if (selected) accent else Color(0xFF1C2333)
    val shape = RoundedCornerShape((size * 0.22f).dp)
    Canvas(
        modifier = Modifier
            .size(size.dp)
            .shadow(3.dp, shape)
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
