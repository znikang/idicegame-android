package com.znikang.idice.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.unit.sp
import com.znikang.idice.GameController
import com.znikang.idice.SoundKit
import com.znikang.idice.net.BidView
import com.znikang.idice.net.StateView
import kotlinx.coroutines.delay

private val red = Color(0xFFE53935)

@Composable
private fun LiarHeader(st: StateView, vm: GameController) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("房號 ${st.code}・🗣️ 吹牛", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("第 ${st.round} / ${st.rounds} 局", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ vm.showRules = true }) { Text("說明") }
        TextButton({ vm.leave() }) { Text("離開") }
    }
}

/** The current bid, big: "電腦 1 喊 4 個 ⚄ 齋". */
@Composable
private fun BidBanner(st: StateView) {
    val gold = MaterialTheme.colorScheme.primary
    val b = st.bid
    Column(
        Modifier.fillMaxWidth().background(Color(0x40000000), RoundedCornerShape(16.dp))
            .border(2.dp, gold.copy(alpha = if (b == null) 0.3f else 1f), RoundedCornerShape(16.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (b == null) {
            Text("還沒有人喊", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("${st.nameOf(b.by)} 喊", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${b.count} 個 ", fontSize = 34.sp, fontWeight = FontWeight.Black, color = gold)
                Die(b.face, size = 40)
                if (b.zhai) Text(" 齋", fontSize = 28.sp, fontWeight = FontWeight.Black, color = red)
            }
            Text(if (b.zhai) "1 不算百搭" else if (b.face == 1) "" else "1 可以當 ${b.face}", fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (st.bids.size > 1) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                st.bids.dropLast(1).takeLast(5).forEach { x ->
                    Text("${st.nameOf(x.by)}:${x.label}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.background(Color(0x30000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
        }
    }
}

/** Smallest legal bid to start the picker from. */
private fun firstLegal(st: StateView): Triple<Int, Int, Boolean> {
    val cur = st.bid
    val start = cur?.count ?: 1
    for (c in start..start + 40) for (f in listOf(2, 3, 4, 5, 6, 1)) for (z in listOf(false, true)) {
        if (st.bidOk(c, f, z)) return Triple(c, f, z || f == 1)
    }
    return Triple(start, 2, false)
}

@Composable
fun PlayLiar(vm: GameController, st: StateView) {
    val me = st.me
    val gold = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    LaunchedEffect(st.bids.size) { if (st.bids.isNotEmpty()) SoundKit.playCard() }
    // hear the others' cups rattling (quietly) and thudding down
    val othersShaking = st.players.any { it.id != st.you && it.connected && it.inRound && it.shaking }
    LaunchedEffect(othersShaking) {
        while (othersShaking) { SoundKit.playShakeTick(0.35f); delay(130L + kotlin.random.Random.nextLong(90)) }
    }
    val othersRolled = st.players.filter { it.id != st.you }.sumOf { it.rolls }
    var lastOthersRolled by remember { mutableIntStateOf(othersRolled) }
    LaunchedEffect(othersRolled) { if (othersRolled > lastOthersRolled) SoundKit.playSlam(); lastOthersRolled = othersRolled }
    LaunchedEffect(st.amTurn, st.allRolled) { if (st.amTurn && st.allRolled) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }

    // the bid picker (starts at the smallest legal raise each time it's your turn)
    val bidKey = "${st.round}-${st.bids.size}"
    var count by remember(bidKey) { mutableIntStateOf(firstLegal(st).first) }
    var face by remember(bidKey) { mutableIntStateOf(firstLegal(st).second) }
    var zhaiPick by remember(bidKey) { mutableStateOf(firstLegal(st).third) }
    val z = zhaiPick || face == 1 || st.zhai
    val ok = st.bidOk(count, face, z)

    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        LiarHeader(st, vm)
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                !st.allRolled -> if (me?.needsRoll == true) "大家一起搖骰盅!" else "等其他人搖好…"
                st.amTurn -> if (st.bid == null) "輪到你先喊" else "輪到你:喊更大,或「開」!"
                else -> "等 ${st.nameOf(st.turnId)} 喊…"
            },
            fontWeight = FontWeight.Bold, fontSize = 17.sp, color = if (st.amTurn && st.allRolled) gold else Color.Unspecified,
        )
        Spacer(Modifier.height(10.dp))
        BidBanner(st)
        Spacer(Modifier.height(12.dp))

        if (st.spectating) {
            Text("本局觀戰中,下一局自動加入", color = gold, fontWeight = FontWeight.Bold)
        } else if (me != null) {
            Text("我的骰盅", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            MyCup(vm, st)
            Spacer(Modifier.height(10.dp))
            if (st.amTurn && st.allRolled && !me.needsRoll) {
                // count
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ if (count > 1) count-- }) { Text("−", fontSize = 20.sp) }
                    Text("$count 個", fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 16.dp))
                    OutlinedButton({ count++ }) { Text("+", fontSize = 20.sp) }
                    Spacer(Modifier.weight(1f))
                    FilterChip(z, { if (!st.zhai && face != 1) zhaiPick = !zhaiPick }, { Text("齋", fontWeight = FontWeight.Bold) },
                        enabled = !st.zhai && face != 1)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (1..6).forEach { f -> Die(f, size = 44, selected = f == face, enabled = true) { face = f } }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (st.bid != null) Button({ vm.openBid() }, Modifier.weight(1f).height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = red, contentColor = Color.White)) {
                        Text("開!", fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                    Button({ vm.bid(count, face, z) }, Modifier.weight(1.4f).height(54.dp), enabled = ok) {
                        Text("喊 ${BidView("", count, face, z).label}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (!ok) Text(if (st.zhai) "已經齋了,只能喊齋;要比現在的大" else "要比現在的大(數量多,或同數量點數大,1 最大)",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(16.dp))
        st.players.filter { it.connected && it.inRound && it.id != st.you }.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                .background(if (p.id == st.turnId) gold.copy(alpha = 0.18f) else Color.Transparent, RoundedCornerShape(10.dp))
                .padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (p.bot) "🤖 " else if (p.host) "👑 " else "") + p.name + if (p.id == st.turnId) "・喊中" else "",
                    Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(if (p.shaking) "搖骰中… " else if (p.needsRoll) "還沒搖 " else "蓋好了 ", fontSize = 12.sp,
                    color = if (p.shaking) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                OtherCup(p.shaking, !p.needsRoll)
            }
        }
    }
}

@Composable
fun RevealLiar(vm: GameController, st: StateView) {
    val gold = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val b = st.bid
    val rows = st.players.filter { it.connected && it.inRound }
    // count the table player by player for suspense
    var shown by remember { mutableIntStateOf(0) }
    var tally by remember { mutableIntStateOf(0) }
    val match = { v: Int -> b != null && (v == b.face || (!b.zhai && b.face != 1 && v == 1)) }
    LaunchedEffect(Unit) {
        delay(600)
        for (r in rows) {
            shown++
            tally += r.dice.count(match)
            SoundKit.playCard()
            delay(700)
        }
        delay(200)
        if (st.loserId == st.you) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) else SoundKit.playWin()
    }
    val done = shown >= rows.size
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
            LiarHeader(st, vm)
            Spacer(Modifier.height(10.dp))
            Text("${st.nameOf(st.openBy)} 開 ${b?.let { st.nameOf(it.by) } ?: ""}!", fontSize = 22.sp, fontWeight = FontWeight.Black, color = red)
            if (b != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("喊 ${b.count} 個 ", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Die(b.face, size = 30)
                Text(if (b.zhai) " 齋" else "", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = red)
                Spacer(Modifier.weight(1f))
                Text("數到 $tally 個", fontSize = 26.sp, fontWeight = FontWeight.Black,
                    color = if (b.count <= tally) gold else MaterialTheme.colorScheme.onSurface)
            }
            if (done) {
                Spacer(Modifier.height(8.dp))
                Text("😵 ${st.nameOf(st.loserId)} 輸了!", fontSize = 26.sp, fontWeight = FontWeight.Black, color = red)
                Text(if (b != null && st.actual >= b.count) "真的有 ${st.actual} 個,喊的人沒吹牛" else "只有 ${st.actual} 個,被抓到吹牛了",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            rows.forEachIndexed { idx, p ->
                val open = idx < shown
                val lose = done && p.id == st.loserId
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .background(Color(0x40000000), RoundedCornerShape(12.dp))
                    .border(if (lose) 2.dp else 0.dp, if (lose) red else Color.Transparent, RoundedCornerShape(12.dp)).padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((if (lose) "😵 " else "") + p.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        if (open) Text("${p.dice.count(match)} 個", color = gold, fontWeight = FontWeight.Bold)
                        Text("  輸 ${-p.score} 次", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.dice.forEach { v -> if (open) Die(v, size = 34, selected = match(v)) else Die(-1, size = 34) }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (done) {
                if (st.amHost) Button({ vm.next() }, Modifier.fillMaxWidth().height(54.dp)) {
                    Text(if (st.round >= st.rounds) "看總結果" else "下一局(${st.nameOf(st.loserId)} 先喊)", fontSize = 18.sp)
                } else Text("等房主繼續…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (done) Confetti()
    }
}

/** A 骰盅 (dice cup): black lacquer with gold bands, a domed lid and a gold knob, lit from the upper left. */
@Composable
fun DiceCup(width: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(width, width * 0.92f)) { drawDiceCup(size.width) }
}

private val CUP_BODY = arrayOf(
    0f to Color(0xFF29292F), 0.04f to Color(0xFF0D0D0F), 0.16f to Color(0xFF1A1A1F), 0.27f to Color(0xFF5C5C66),
    0.30f to Color(0xFFC7C7D1), 0.33f to Color(0xFF52525C), 0.45f to Color(0xFF1F1F24), 0.70f to Color(0xFF0A0A0D),
    0.90f to Color(0xFF121214), 0.97f to Color(0xFF33333B), 1f to Color(0xFF0F0F12),
)
private val CUP_GOLD = arrayOf(
    0f to Color(0xFF664210), 0.12f to Color(0xFF9E7024), 0.27f to Color(0xFFFADB85), 0.31f to Color(0xFFFFF7D1),
    0.36f to Color(0xFFE6B347), 0.6f to Color(0xFFA87521), 0.88f to Color(0xFF754D12), 0.96f to Color(0xFFBF8F38), 1f to Color(0xFF59380D),
)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDiceCup(W: Float) {
    fun rect(cx: Float, cy: Float, rx: Float, ry: Float) = androidx.compose.ui.geometry.Rect(cx - rx, cy - ry, cx + rx, cy + ry)
    val oy = -0.13f * W
    val rt = 0.37f * W; val rb = 0.47f * W
    val et = 0.115f * W; val eb = 0.14f * W
    val cx = W / 2
    val yt = oy + et * 2.6f + W * 0.05f
    val yb = oy + W * 0.82f + et * 1.6f - eb
    // cast shadow + contact shadow
    withTransform({ scale(1f, 0.32f, androidx.compose.ui.geometry.Offset(cx + W * 0.06f, yb + eb * 0.15f)) }) {
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(
            0.45f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent,
            center = androidx.compose.ui.geometry.Offset(cx + W * 0.06f, yb + eb * 0.15f), radius = rb * 1.35f),
            rb * 1.35f, androidx.compose.ui.geometry.Offset(cx + W * 0.06f, yb + eb * 0.15f))
    }
    drawOval(Color.Black.copy(alpha = 0.55f), rect(cx, yb, rb * 1.02f, eb * 1.05f).topLeft, rect(cx, yb, rb * 1.02f, eb * 1.05f).size)
    // a horizontal slice of the tapered body between fractions f0..f1 (front-facing)
    fun section(f0: Float, f1: Float, stops: Array<Pair<Float, Color>>) {
        val y0 = yt + (yb - yt) * f0; val y1 = yt + (yb - yt) * f1
        val r0 = rt + (rb - rt) * f0; val r1 = rt + (rb - rt) * f1
        val e0 = et + (eb - et) * f0; val e1 = et + (eb - et) * f1
        val path = androidx.compose.ui.graphics.Path().apply {
            arcTo(rect(cx, y0, r0, e0), 0f, 180f, true)
            lineTo(cx - r1, y1)
            arcTo(rect(cx, y1, r1, e1), 180f, -180f, false)
            close()
        }
        drawPath(path, androidx.compose.ui.graphics.Brush.horizontalGradient(*stops, startX = cx - r1, endX = cx + r1))
        if (stops === CUP_GOLD) {
            drawArc(Color(0xE6FFF2BF), 0f, 180f, false, rect(cx, y0, r0, e0).topLeft, rect(cx, y0, r0, e0).size,
                style = androidx.compose.ui.graphics.drawscope.Stroke(W * 0.006f))
            drawArc(Color(0xCC331F05), 0f, 180f, false, rect(cx, y1, r1, e1).topLeft, rect(cx, y1, r1, e1).size,
                style = androidx.compose.ui.graphics.drawscope.Stroke(W * 0.008f))
        }
    }
    section(0f, 1f, CUP_BODY)
    section(0f, 0.09f, CUP_GOLD)
    section(0.86f, 0.97f, CUP_GOLD)
    // embossed gold die face on the front
    val ey = yt + (yb - yt) * 0.53f; val er = W * 0.1f; val ex = cx - W * 0.03f
    drawCircle(Color.Black.copy(alpha = 0.5f), er, androidx.compose.ui.geometry.Offset(ex + W * 0.004f, ey + W * 0.006f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(W * 0.016f))
    drawCircle(androidx.compose.ui.graphics.Brush.horizontalGradient(*CUP_GOLD, startX = ex - er, endX = ex + er), er,
        androidx.compose.ui.geometry.Offset(ex, ey), style = androidx.compose.ui.graphics.drawscope.Stroke(W * 0.014f))
    for ((dx, dy) in listOf(-1 to -1, 1 to 1, 0 to 0, 1 to -1, -1 to 1)) {
        val p = androidx.compose.ui.geometry.Offset(ex + dx * er * 0.42f, ey + dy * er * 0.42f)
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(0f to Color(0xFFFFF2BF), 1f to Color(0xFF996B1F),
            center = p - androidx.compose.ui.geometry.Offset(er * 0.04f, er * 0.04f), radius = er * 0.15f), er * 0.15f, p)
    }
    // gold lip, then the domed lid
    drawOval(androidx.compose.ui.graphics.Brush.horizontalGradient(*CUP_GOLD, startX = cx - rt, endX = cx + rt),
        rect(cx, yt, rt, et).topLeft, rect(cx, yt, rt, et).size)
    val dr = rt * 0.9f; val de = et * 0.82f; val dh = et * 1.15f
    val dome = androidx.compose.ui.graphics.Path().apply {
        arcTo(rect(cx, yt, dr, de), 0f, 180f, true)
        arcTo(rect(cx, yt, dr, de + dh), 180f, 180f, false)
        close()
    }
    drawPath(dome, androidx.compose.ui.graphics.Brush.radialGradient(
        0f to Color(0xFFD9D9E6), 0.12f to Color(0xFF61616B), 0.45f to Color(0xFF1F1F24), 1f to Color(0xFF08080A),
        center = androidx.compose.ui.geometry.Offset(cx - dr * 0.35f, yt - dh * 0.75f), radius = dr * 1.05f))
    // knob
    val kx = cx; val ky = yt - dh * 0.95f; val kr = rt * 0.17f
    drawOval(Color.Black.copy(alpha = 0.45f), rect(kx + W * 0.01f, ky + kr * 0.55f, kr * 1.05f, kr * 0.45f).topLeft,
        rect(kx + W * 0.01f, ky + kr * 0.55f, kr * 1.05f, kr * 0.45f).size)
    drawOval(androidx.compose.ui.graphics.Brush.radialGradient(
        0f to Color(0xFFFFF7D1), 0.35f to Color(0xFFF2C254), 1f to Color(0xFF734A0F),
        center = androidx.compose.ui.geometry.Offset(kx - kr * 0.4f, ky - kr * 0.4f), radius = kr * 1.1f),
        rect(kx, ky, kr, kr * 0.8f).topLeft, rect(kx, ky, kr, kr * 0.8f).size)
}

/** Wobble amount while shaking: an angle and a sideways jitter that keep changing. */
@Composable
fun rememberWobble(on: Boolean): Pair<Float, Float> {
    var angle by remember { mutableStateOf(0f) }
    var dx by remember { mutableStateOf(0f) }
    LaunchedEffect(on) {
        if (!on) { angle = 0f; dx = 0f; return@LaunchedEffect }
        var k = 0
        while (true) {
            k++
            angle = (if (k % 2 == 0) 1 else -1) * (7f + kotlin.random.Random.nextFloat() * 9f)
            dx = (kotlin.random.Random.nextFloat() * 2 - 1) * 10f
            delay(70L + kotlin.random.Random.nextLong(40))
        }
    }
    val a by androidx.compose.animation.core.animateFloatAsState(angle, androidx.compose.animation.core.tween(60), label = "wob")
    val x by androidx.compose.animation.core.animateFloatAsState(dx, androidx.compose.animation.core.tween(60), label = "wobx")
    return a to x
}

/**
 * Your cup over your dice. Shake the phone (or hold the button) and it rattles; stop and it slams down.
 * Tap the cup to lift it and peek, tap again to cover.
 */
@Composable
fun MyCup(vm: GameController, st: StateView) {
    val me = st.me ?: return
    val view = LocalView.current
    val shaking = vm.cupShaking
    var lifted by remember(st.round) { mutableStateOf(false) }
    val (ang, jit) = rememberWobble(shaking)
    // rattle + haptic ticks while shaking
    LaunchedEffect(shaking) {
        while (shaking) {
            SoundKit.playShakeTick()
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            delay(95L + kotlin.random.Random.nextLong(70))
        }
    }
    // slam: thud + heavy buzz + squash, then peek automatically once
    val squash = remember { androidx.compose.animation.core.Animatable(1f) }
    val drop = remember { androidx.compose.animation.core.Animatable(0f) }
    var seenSlams by remember { mutableIntStateOf(vm.cupSlams) }
    LaunchedEffect(vm.cupSlams) {
        if (vm.cupSlams == seenSlams) return@LaunchedEffect
        seenSlams = vm.cupSlams
        drop.snapTo(-40f)
        drop.animateTo(0f, tween(110))
        SoundKit.playSlam()
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        squash.snapTo(0.86f)
        squash.animateTo(1f, spring(0.35f, 500f))
        delay(500)
        lifted = true
    }
    val liftY by androidx.compose.animation.core.animateDpAsState(if (lifted && !me.needsRoll) (-125).dp else 0.dp,
        spring(0.6f, 300f), label = "lift")
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.BottomCenter) {
        FeltTray(spacing = 8.dp, vertical = 20.dp) {
            me.dice.forEachIndexed { i, v ->
                val b = st.bid
                val hit = b != null && v in 1..6 && (v == b.face || (!st.zhai && b.face != 1 && v == 1))
                AnimatedDie(v, size = 38, selected = hit, animateOnAppear = false, delayMs = i * 50)
            }
        }
        DiceCup(250.dp, Modifier
            .offset(x = jit.dp, y = liftY + drop.value.dp)
            .graphicsLayer { rotationZ = ang; rotationX = ang * 0.9f; rotationY = jit * 1.2f; cameraDistance = 10f * density; scaleY = squash.value; scaleX = 2f - squash.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.9f) }
            .clickable(enabled = !me.needsRoll, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                lifted = !lifted
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            })
    }
    Spacer(Modifier.height(6.dp))
    if (me.needsRoll) {
        val holdSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val pressed by holdSrc.collectIsPressedAsState()
        var wasPressed by remember { mutableStateOf(false) }
        LaunchedEffect(pressed) {
            if (pressed) { wasPressed = true; vm.cupHold(true) } else if (wasPressed) { wasPressed = false; vm.cupHold(false) }
        }
        Text(if (shaking) "🫨 搖搖搖…停下來就蓋下去!" else "搖手機搖骰盅!(或按住下面的按鈕)",
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Button({}, Modifier.fillMaxWidth().height(56.dp), interactionSource = holdSrc) {
            Text(if (pressed) "放開就蓋下!" else "✊ 按住搖骰", fontSize = 18.sp)
        }
    } else {
        Text(if (lifted) "點骰盅蓋回去" else "點骰盅偷看你的骰子 👀", fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Someone else's cup, small: wobbles while they shake. */
@Composable
fun OtherCup(shaking: Boolean, rolled: Boolean) {
    val (ang, jit) = rememberWobble(shaking)
    DiceCup(48.dp, Modifier.offset(x = (jit / 3).dp).graphicsLayer {
        rotationZ = ang; rotationX = ang * 0.9f; cameraDistance = 10f * density; alpha = if (rolled || shaking) 1f else 0.45f
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
    })
}
