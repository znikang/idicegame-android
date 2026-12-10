package com.znikang.idice.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

val Gold = Color(0xFFE3B54A)

/**
 * Casino room backdrop: wine-red gradient, a warm overhead light, a faint gold diamond
 * lattice, and a dark vignette at the edges.
 */
@Composable
fun CasinoBackground(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            val w = size.width; val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3A0A14), Color(0xFF22060C), Color(0xFF14040A))))
            drawRect(Brush.radialGradient(listOf(Color(0x4DFF9E6B), Color.Transparent),
                center = Offset(w / 2f, h * 0.16f), radius = w * 0.95f))
            val step = 34.dp.toPx()
            val line = Gold.copy(alpha = 0.06f)
            var k = floor(-h / step) * step
            while (k <= w + h) {
                drawLine(line, Offset(k, 0f), Offset(k + h, h), strokeWidth = 1.dp.toPx())
                drawLine(line, Offset(k, 0f), Offset(k - h, h), strokeWidth = 1.dp.toPx())
                k += step
            }
            val gem = 3.dp.toPx()
            val gems = Path()
            var y = 0f
            while (y <= h) {
                var x = 0f
                while (x <= w) {
                    gems.moveTo(x, y - gem); gems.lineTo(x + gem, y); gems.lineTo(x, y + gem); gems.lineTo(x - gem, y); gems.close()
                    x += step
                }
                y += step
            }
            drawPath(gems, Gold.copy(alpha = 0.12f))
            drawRect(Brush.radialGradient(
                0f to Color.Transparent,
                (min(w, h) * 0.35f) / (max(w, h) * 0.8f) to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.55f),
                center = Offset(w / 2f, h * 0.45f), radius = max(w, h) * 0.8f))
        }
    ) { content() }
}
