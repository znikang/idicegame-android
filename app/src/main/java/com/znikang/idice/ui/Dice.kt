package com.znikang.idice.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---- a real 3D die: a cube rotated by a quaternion, projected with perspective, lit, with pips ----

class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(o: Quat) = Quat(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )

    fun rotate(v: FloatArray): FloatArray {
        val tx = 2f * (y * v[2] - z * v[1])
        val ty = 2f * (z * v[0] - x * v[2])
        val tz = 2f * (x * v[1] - y * v[0])
        return floatArrayOf(
            v[0] + w * tx + (y * tz - z * ty),
            v[1] + w * ty + (z * tx - x * tz),
            v[2] + w * tz + (x * ty - y * tx),
        )
    }

    companion object {
        val I = Quat(1f, 0f, 0f, 0f)
        fun axis(ax: Float, ay: Float, az: Float, deg: Float): Quat {
            val h = (deg * PI / 360.0).toFloat(); val s = sin(h)
            return Quat(cos(h), ax * s, ay * s, az * s)
        }
        fun random(): Quat {
            val u1 = Random.nextFloat(); val u2 = Random.nextFloat(); val u3 = Random.nextFloat()
            val a = sqrt(1f - u1); val b = sqrt(u1); val t = 2f * PI.toFloat()
            return Quat(a * sin(t * u2), a * cos(t * u2), b * sin(t * u3), b * cos(t * u3))
        }
        fun slerp(a: Quat, b0: Quat, t: Float): Quat {
            var b = b0
            var d = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            if (d < 0f) { b = Quat(-b.w, -b.x, -b.y, -b.z); d = -d }
            if (d > 0.9995f) {
                val q = Quat(a.w + (b.w - a.w) * t, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
                val n = sqrt(q.w * q.w + q.x * q.x + q.y * q.y + q.z * q.z)
                return Quat(q.w / n, q.x / n, q.y / n, q.z / n)
            }
            val th = acos(d); val s = sin(th)
            val wa = sin((1 - t) * th) / s; val wb = sin(t * th) / s
            return Quat(a.w * wa + b.w * wb, a.x * wa + b.x * wb, a.y * wa + b.y * wb, a.z * wa + b.z * wb)
        }
    }
}

private class Face(val value: Int, val n: FloatArray, val u: FloatArray, val v: FloatArray)
private fun v3(x: Int, y: Int, z: Int) = floatArrayOf(x.toFloat(), y.toFloat(), z.toFloat())

// y is up; +z faces the viewer. Opposite faces sum to 7. u = face "right", v = face "up".
private val FACES = listOf(
    Face(1, v3(0, 0, 1), v3(1, 0, 0), v3(0, 1, 0)),
    Face(6, v3(0, 0, -1), v3(-1, 0, 0), v3(0, 1, 0)),
    Face(2, v3(1, 0, 0), v3(0, 0, -1), v3(0, 1, 0)),
    Face(5, v3(-1, 0, 0), v3(0, 0, 1), v3(0, 1, 0)),
    Face(3, v3(0, 1, 0), v3(1, 0, 0), v3(0, 0, -1)),
    Face(4, v3(0, -1, 0), v3(1, 0, 0), v3(0, 0, 1)),
)

// resting pose: the value faces the viewer, tilted so the top and right faces show too
private val TILT = Quat.axis(1f, 0f, 0f, 22f) * Quat.axis(0f, 1f, 0f, -28f)
fun restQuat(value: Int): Quat = TILT * when (value) {
    6 -> Quat.axis(0f, 1f, 0f, 180f)
    2 -> Quat.axis(0f, 1f, 0f, -90f)
    5 -> Quat.axis(0f, 1f, 0f, 90f)
    3 -> Quat.axis(1f, 0f, 0f, 90f)
    4 -> Quat.axis(1f, 0f, 0f, -90f)
    else -> Quat.I
}

private fun pips(v: Int): List<Pair<Float, Float>> {
    val a = 0.5f
    return when (v) {
        1 -> listOf(0f to 0f)
        2 -> listOf(-a to a, a to -a)
        3 -> listOf(-a to a, 0f to 0f, a to -a)
        4 -> listOf(-a to a, a to a, -a to -a, a to -a)
        5 -> listOf(-a to a, a to a, 0f to 0f, -a to -a, a to -a)
        6 -> listOf(-a to a, -a to 0f, -a to -a, a to a, a to 0f, a to -a)
        else -> emptyList()
    }
}

private val LIGHT = run {
    val l = floatArrayOf(-0.35f, 0.55f, 0.76f)
    val n = sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]); floatArrayOf(l[0] / n, l[1] / n, l[2] / n)
}
private val RED = Color(0xFFD32F2F)

class DieStyle(val face: Color, val pip: Color, val redOne: Boolean, val outline: Color?, val blank: Boolean, val alpha: Float)

private fun styleFor(value: Int, selected: Boolean, taken: Boolean, accent: Color) = if (value == -1) DieStyle(
    face = Color(0xFF6B1A28), pip = Color.Transparent, redOne = false, outline = null, blank = true, alpha = 1f,
) else DieStyle(
    face = when { selected -> lerp(Color.White, accent, 0.22f); taken -> Color(0xFFD9D9D9); else -> Color.White },
    pip = when { taken -> Color(0xFF8C8C8C); selected -> Color(0xFF7A5510); else -> Color(0xFF1C2333) },
    redOne = !taken && !selected,
    outline = if (selected) accent else null,
    blank = value !in 1..6,
    alpha = if (value in 1..6) 1f else 0.55f,
)

private fun shade(c: Color, k: Float) =
    Color(min(1f, c.red * k), min(1f, c.green * k), min(1f, c.blue * k), c.alpha)

private fun DrawScope.drawDie3D(q: Quat, cx: Float, cy: Float, half: Float, squash: Float, st: DieStyle) {
    val dist = 5.5f
    fun proj(p: FloatArray): Offset {
        val r = q.rotate(p); val k = dist / (dist - r[2])
        return Offset(cx + r[0] * k * half * (2f - squash), cy - r[1] * k * half * squash)
    }
    fun pt(f: Face, a: Float, b: Float) = floatArrayOf(
        f.n[0] + f.u[0] * a + f.v[0] * b, f.n[1] + f.u[1] * a + f.v[1] * b, f.n[2] + f.u[2] * a + f.v[2] * b)
    fun poly(ps: List<Offset>) = Path().apply { moveTo(ps[0].x, ps[0].y); for (p in ps.drop(1)) lineTo(p.x, p.y); close() }

    for (f in FACES) {
        val c0 = proj(pt(f, -1f, -1f)); val c1 = proj(pt(f, 1f, -1f))
        val c2 = proj(pt(f, 1f, 1f)); val c3 = proj(pt(f, -1f, 1f))
        val cross = (c1.x - c0.x) * (c3.y - c0.y) - (c1.y - c0.y) * (c3.x - c0.x)
        if (cross >= 0f) continue                       // facing away
        val nr = q.rotate(f.n)
        val lum = 0.6f + 0.4f * max(0f, nr[0] * LIGHT[0] + nr[1] * LIGHT[1] + nr[2] * LIGHT[2])
        // bevel: the full face in a darker tone, then a rounded inner face on top
        drawPath(poly(listOf(c0, c1, c2, c3)), shade(st.face, lum * 0.72f), alpha = st.alpha)
        val s = 0.88f; val r = 0.3f; val e = s - r
        val rounded = ArrayList<Offset>(20)
        for ((k, ctr) in listOf(e to e, -e to e, -e to -e, e to -e).withIndex()) {
            for (i in 0..4) {
                val t = (k * 90f + i * 22.5f) * PI.toFloat() / 180f
                rounded.add(proj(pt(f, ctr.first + r * cos(t), ctr.second + r * sin(t))))
            }
        }
        drawPath(poly(rounded), shade(st.face, lum), alpha = st.alpha)
        st.outline?.let { drawPath(poly(listOf(c0, c1, c2, c3)), it, style = Stroke(2.5.dp.toPx())) }
        if (st.blank) continue
        for ((a, b) in pips(f.value)) {
            val pr = if (f.value == 1) 0.27f else 0.17f
            val col = if (st.redOne && (f.value == 1 || f.value == 4)) RED else st.pip
            val ring = (0 until 14).map { i ->
                val t = i / 14f * 2f * PI.toFloat(); proj(pt(f, a + pr * cos(t), b + pr * sin(t)))
            }
            drawPath(poly(ring), shade(col, 0.75f + 0.25f * lum), alpha = st.alpha)
        }
    }
}

private fun DrawScope.drawDieScene(q: Quat, lift: Float, squash: Float, st: DieStyle) {
    val s = size.minDimension
    val half = s * 0.27f
    val cx = size.width / 2f
    val baseCy = size.height / 2f
    val ground = baseCy + half * 1.25f
    val sw = half * 2.4f * (1f - 0.35f * lift); val sh = half * 0.5f
    drawOval(Color.Black.copy(alpha = 0.28f * (1f - 0.6f * lift) * st.alpha),
        topLeft = Offset(cx - sw / 2f, ground - sh / 2f), size = Size(sw, sh))
    drawDie3D(q, cx, baseCy - lift * s * 0.55f, half, squash, st)
}

/** Sample a keyframed tumble; global ease-out so it spins fast then settles. */
private fun sample(keys: List<Quat>, p: Float): Quat {
    if (keys.size == 1) return keys[0]
    val e = 1f - (1f - p.coerceIn(0f, 1f)).pow(2.2f)
    val segs = keys.size - 1
    val f = e * segs
    val i = min(segs - 1, f.toInt())
    return Quat.slerp(keys[i], keys[i + 1], f - i)
}

/** A die at rest. [selected] marks it for take-out; [taken] dice are committed (grey). */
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
    val src = remember { MutableInteractionSource() }
    Canvas(Modifier.size(size.dp).then(if (enabled) Modifier.clickable(src, null, onClick = onClick) else Modifier)) {
        drawDieScene(restQuat(value), 0f, 1f, styleFor(value, selected, taken, accent))
    }
}

/**
 * A 3D die that tumbles whenever [value] changes: it lifts off, spins through random
 * orientations (every face shows its real pips), slows down, lands on [value] and squashes.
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
    rollKey: Int = 0,
    onClick: () -> Unit = {},
) {
    val accent = MaterialTheme.colorScheme.primary
    var keys by remember { mutableStateOf(listOf(restQuat(value))) }
    val prog = remember { Animatable(1f) }
    val lift = remember { Animatable(0f) }
    val squash = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    val feedback = LocalHapticFeedback.current
    val src = remember { MutableInteractionSource() }

    LaunchedEffect(value, rollKey) {
        val target = restQuat(value)
        val skip = taken || (value !in 1..6 && value != -1) || (first && !animateOnAppear)
        first = false
        if (skip) {
            keys = listOf(target); prog.snapTo(1f); lift.snapTo(0f); squash.snapTo(1f)
            return@LaunchedEffect
        }
        val q0 = sample(keys, prog.value)
        keys = listOf(q0, Quat.random(), Quat.random(), target)
        prog.snapTo(0f); squash.snapTo(1f)
        delay(delayMs.toLong())
        val total = 900
        val liftJob = launch {
            lift.animateTo(1f, tween(180, easing = LinearOutSlowInEasing))
            lift.animateTo(0.8f, tween(total - 380, easing = LinearEasing))
            lift.animateTo(0f, tween(200, easing = FastOutLinearInEasing))
        }
        prog.animateTo(1f, tween(total, easing = LinearEasing))
        liftJob.join()
        if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        squash.animateTo(0.84f, tween(60))
        squash.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    }

    Canvas(Modifier.size(size.dp).then(if (enabled) Modifier.clickable(src, null, onClick = onClick) else Modifier)) {
        drawDieScene(sample(keys, prog.value), lift.value, squash.value, styleFor(value, selected, taken, accent))
    }
}
