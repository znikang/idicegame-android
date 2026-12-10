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
    val myDiceKey = (me?.dice?.joinToString(",") ?: "") + "#${st.round}"
    LaunchedEffect(myDiceKey) { if (me != null && !me.needsRoll && me.dice.any { it in 1..6 }) SoundKit.playRoll() }
    LaunchedEffect(st.bids.size) { if (st.bids.isNotEmpty()) SoundKit.playCard() }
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
                !st.allRolled -> if (me?.needsRoll == true) "搖手機或按「擲骰」" else "等其他人擲骰…"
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
            Text("我的骰子(只有你看得到)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            FeltTray(spacing = 8.dp, vertical = 20.dp) {
                me.dice.forEachIndexed { i, v ->
                    val hit = st.bid != null && v in 1..6 && (v == st.bid!!.face || (!st.zhai && st.bid!!.face != 1 && v == 1))
                    AnimatedDie(v, size = 48, selected = hit, delayMs = i * 70, haptic = true)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (me.needsRoll) {
                Button({ vm.roll() }, Modifier.fillMaxWidth().height(56.dp)) { Text("🎲 擲骰(或搖手機)", fontSize = 18.sp) }
            } else if (st.amTurn && st.allRolled) {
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
                if (p.needsRoll) Text("…擲骰中 ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                p.dice.forEachIndexed { i, v -> AnimatedDie(v, size = 26, animateOnAppear = false, delayMs = i * 40, rollKey = p.rolls) }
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
