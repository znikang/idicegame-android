package com.znikang.idice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.random.Random

private val FeltLight = Color(0xFF1F8048)
private val FeltDark = Color(0xFF0A4424)
private val Wood = listOf(Color(0xFF9A6534), Color(0xFF5E3B1B), Color(0xFF8A5629), Color(0xFF4E3016))

/** A green-felt dice table with a wooden rim. Dice can jump above it (no clipping). */
@Composable
fun FeltTray(
    modifier: Modifier = Modifier,
    rim: Dp = 6.dp,
    spacing: Dp = 8.dp,
    vertical: Dp = 20.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val specks = remember { List(320) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    Row(
        modifier
            .fillMaxWidth()
            .shadow(6.dp, RoundedCornerShape(18.dp), clip = false)
            .background(Brush.linearGradient(Wood), RoundedCornerShape(18.dp))
            .padding(rim)
            .drawBehind {
                val r = CornerRadius(12.dp.toPx())
                // felt: lighter in the middle, darker toward the edges
                drawRoundRect(
                    Brush.radialGradient(listOf(FeltLight, FeltDark), center = center,
                        radius = max(size.width, size.height) * 0.62f),
                    cornerRadius = r,
                )
                // cloth texture: tiny light/dark specks
                val inset = 6.dp.toPx()
                for ((x, y, a) in specks) {
                    val c = if (a > 0.5f) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.09f)
                    drawCircle(c, radius = 0.9.dp.toPx(),
                        center = Offset(inset + x * (size.width - 2 * inset), inset + y * (size.height - 2 * inset)))
                }
                // inner shadow under the rim
                drawRoundRect(Color.Black.copy(alpha = 0.35f), cornerRadius = r, style = Stroke(3.dp.toPx()))
                drawRoundRect(Color.Black.copy(alpha = 0.15f), cornerRadius = r,
                    topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                    size = size.copy(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                    style = Stroke(3.dp.toPx()))
            }
            .padding(horizontal = 8.dp, vertical = vertical),
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
