package com.znikang.idice.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.znikang.idice.GameController
import com.znikang.idice.SoundKit
import com.znikang.idice.game.Cards
import com.znikang.idice.net.PlayerView
import com.znikang.idice.net.StateView
import kotlinx.coroutines.delay

val EMOTES = listOf("😏", "😱", "🙏", "😂", "🤫", "😈")

/** Shows a player's latest quick reaction for a couple of seconds (keyed by its sequence number). */
@Composable
fun EmoteBubble(p: PlayerView?, size: Int = 26) {
    var shown by remember { mutableStateOf(false) }
    val seq = p?.emoteSeq ?: 0
    var seen by remember { mutableIntStateOf(seq) }
    LaunchedEffect(seq) {
        if (seq != seen) { seen = seq; shown = true; delay(2500); shown = false }
    }
    AnimatedVisibility(shown && p != null, enter = scaleIn(spring(0.4f)) + fadeIn(), exit = fadeOut()) {
        Text(p?.emote ?: "", fontSize = size.sp)
    }
}

@Composable
private fun OldMaidHeader(st: StateView, vm: GameController) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("房號 ${st.code}・👻 抽鬼牌", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("第 ${st.round} / ${st.rounds} 局", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ vm.showRules = true }) { Text("說明") }
        TextButton({ vm.leave() }) { Text("離開") }
    }
}

@Composable
private fun SeatChip(p: PlayerView, st: StateView) {
    val gold = MaterialTheme.colorScheme.primary
    val drawing = p.id == st.turnId
    val target = p.id == st.target
    val hl = drawing || target
    Box {
        Column(
            Modifier.width(92.dp)
                .background(if (hl) gold.copy(alpha = 0.22f) else Color(0x40000000), RoundedCornerShape(12.dp))
                .border(if (hl) 2.dp else 0.dp, if (drawing) gold else if (target) Color(0xFFFF8A80) else Color.Transparent, RoundedCornerShape(12.dp))
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text((if (p.bot) "🤖 " else if (p.host) "👑 " else "") + p.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            if (p.place >= 0) Text("✅ 第 ${p.place + 1} 個出完", fontSize = 12.sp, color = gold)
            else Row(verticalAlignment = Alignment.CenterVertically) {
                CardBack(18.dp)
                Text(" × ${p.count}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(2.dp))
            Text(when { drawing -> "抽牌中…"; target -> "被抽"; else -> " " }, fontSize = 12.sp,
                color = if (hl) gold else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-10).dp)) { EmoteBubble(p) }
    }
}

/** A row of cards, overlapped to fit; the card at [aim] rises with a pointing finger. */
@Composable
private fun CardRow(cards: List<Int?>, cw: Dp, aim: Int?, aimColor: Color, height: Dp, onTap: ((Int) -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val n = cards.size
        val step = if (n <= 1) 0.dp else minOf(cw * 0.8f, (maxWidth - cw) / (n - 1))
        val src = remember { MutableInteractionSource() }
        val left = if (n <= 1) (maxWidth - cw) / 2 else (maxWidth - cw - step * (n - 1)) / 2
        cards.forEachIndexed { i, c ->
            val up by animateDpAsState(if (i == aim) 0.dp else 22.dp, spring(0.55f, Spring.StiffnessMedium), label = "aim")
            val m = Modifier.offset(x = left + step * i, y = up).let { if (onTap != null) it.clickable(src, null) { onTap(i) } else it }
            Box(m) {
                if (c == null) CardBack(cw) else CardFace(c, cw)
                if (i == aim) Box(Modifier.size(cw, cw * 1.42f).border(3.dp, aimColor, RoundedCornerShape(cw * 0.14f)))
            }
            if (i == aim) Text("👆", fontSize = 22.sp, modifier = Modifier.offset(x = left + step * i + cw * 0.25f, y = cw * 1.42f + 22.dp - 18.dp))
        }
    }
}

@Composable
fun PlayOldMaid(vm: GameController, st: StateView) {
    val me = st.me
    val gold = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val target = st.players.firstOrNull { it.id == st.target }
    // your own pick shows instantly (the host echoes it to everyone); tap it again to pull it out
    var picked by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(st.drawSeq, st.turnId) { picked = null }
    LaunchedEffect(st.aim) { if (st.aim == null) picked = null }
    val shownAim = if (st.amTurn) picked ?: st.aim else st.aim
    val onPick: (Int) -> Unit = { i ->
        if (i == shownAim) { vm.draw(i); picked = null }
        else { picked = i; vm.aim(i); view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }
    // feel the finger moving over your own cards
    LaunchedEffect(st.aim) { if (st.amTarget && st.aim != null) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    // sound + haptic on every draw; a buzz when the joker lands in (or leaves) your hand
    LaunchedEffect(st.drawSeq) {
        if (st.drawSeq > 0) {
            SoundKit.playCard()
            if (st.drawCard == Cards.JOKER) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }
    val lastLine: String? = when {
        st.drawSeq == 0 -> null
        st.drawBy == st.you -> when {
            st.drawCard == Cards.JOKER -> "你抽到鬼牌了 😱"
            st.drawPair.isNotEmpty() -> "你抽到 ${Cards.name(st.drawCard ?: st.drawPair.last())},配成一對丟掉!"
            else -> "你抽到 ${st.drawCard?.let { Cards.name(it) } ?: ""},沒配對"
        }
        st.drawFrom == st.you -> when {
            st.drawCard == Cards.JOKER -> "${st.nameOf(st.drawBy)} 抽走了你的鬼牌 😏"
            else -> "${st.nameOf(st.drawBy)} 抽走了你的 ${st.drawCard?.let { Cards.name(it) } ?: ""}" +
                if (st.drawPair.isNotEmpty()) ",他配成一對" else ""
        }
        st.drawPair.isNotEmpty() -> "${st.nameOf(st.drawBy)} 抽了 ${st.nameOf(st.drawFrom)} 一張,配成一對丟掉"
        else -> "${st.nameOf(st.drawBy)} 抽了 ${st.nameOf(st.drawFrom)} 一張,沒配對"
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OldMaidHeader(st, vm)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            st.players.filter { it.connected && it.inRound && it.id != st.you }.forEach { SeatChip(it, st) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                st.amTurn -> "輪到你:抽 ${target?.name ?: ""} 的一張牌"
                st.amTarget -> "${st.nameOf(st.turnId)} 要抽你的牌!"
                else -> "${st.nameOf(st.turnId)} 正在抽 ${target?.name ?: ""} 的牌"
            },
            fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (st.amTurn || st.amTarget) gold else Color.Unspecified,
        )
        Spacer(Modifier.height(6.dp))
        // the table: the hand being drawn from, face down (you see your own hand below instead)
        FeltTray(spacing = 4.dp, vertical = 14.dp) {
            if (target == null || st.amTarget) {
                Text(if (st.amTarget) "他正在挑你的牌 👇" else " ", color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.height(40.dp).wrapContentHeight())
            } else {
                CardRow(List(target.count) { null }, 44.dp, shownAim, gold, 100.dp,
                    if (st.amTurn) onPick else null)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (lastLine != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(lastLine, fontSize = 14.sp, modifier = Modifier.weight(1f))
                st.drawPair.forEach { CardFace(it, 26.dp, modifier = Modifier.padding(start = 2.dp)) }
            }
        }
        if (st.amTurn) {
            Spacer(Modifier.height(8.dp))
            Button({ shownAim?.let { vm.draw(it); picked = null } }, Modifier.fillMaxWidth().height(50.dp), enabled = shownAim != null) {
                Text(if (shownAim == null) "先選一張牌" else "抽這張!(或再點一下那張牌)", fontSize = 16.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        if (me != null && !st.spectating) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (me.place >= 0) "✅ 你第 ${me.place + 1} 個出完了" else "我的牌(${me.cards?.size ?: 0})",
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                EmoteBubble(me, 22)
                if (me.place < 0) TextButton({ vm.shuffleHand() }) { Text(if (st.amTarget) "🔀 洗牌!" else "🔀 洗牌") }
            }
            if (me.place < 0) CardRow(me.cards ?: emptyList(), 46.dp, if (st.amTarget) st.aim else null, Color(0xFFFF5252), 100.dp, null)
            if (st.amTarget && st.aim != null) Text("👆 ${st.nameOf(st.turnId)} 正指著這張", color = Color(0xFFFF8A80), fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                EMOTES.forEach { e ->
                    Text(e, fontSize = 26.sp, modifier = Modifier.clip12().clickable { vm.emote(e) }.padding(6.dp))
                }
            }
        }
    }
    DrawReveal(st)
    }
}

/**
 * The moment of the draw: the card is pulled out face down, then flips — for the drawer (what you got)
 * and the one drawn from (what you lost). Everyone else sees the back slide by. Keyed by drawSeq.
 */
@Composable
private fun DrawReveal(st: StateView) {
    val seq = st.drawSeq
    var shownSeq by remember { mutableIntStateOf(seq) }
    val rise = remember { Animatable(0f) }
    val flip = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    var active by remember { mutableStateOf(false) }
    val mine = st.drawBy == st.you || st.drawFrom == st.you
    LaunchedEffect(seq) {
        if (seq == shownSeq || seq == 0) return@LaunchedEffect
        shownSeq = seq
        active = true
        rise.snapTo(0f); flip.snapTo(0f); alpha.snapTo(1f)
        rise.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        if (mine && st.drawCard != null) { delay(250); flip.animateTo(1f, tween(420)) }
        delay(if (st.drawCard == Cards.JOKER) 1300 else 1000)
        alpha.animateTo(0f, tween(300))
        active = false
    }
    if (!active) return
    val card = st.drawCard
    val joker = card == Cards.JOKER && mine
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }
        .background(if (joker) Color(0x997B3FC4) else Color(0x66000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.graphicsLayer {
                translationY = (1f - rise.value) * 500f
                scaleX = 0.6f + 0.6f * rise.value; scaleY = scaleX
                rotationY = 180f * (1f - flip.value)
                cameraDistance = 12f * density
            }) {
                if (flip.value >= 0.5f && card != null) CardFace(card, 110.dp) else CardBack(110.dp)
            }
            Spacer(Modifier.height(22.dp))
            val text = when {
                !mine -> "${st.nameOf(st.drawBy)} 抽走 ${st.nameOf(st.drawFrom)} 一張" + if (st.drawPair.isNotEmpty()) " → 配對!" else ""
                flip.value < 0.5f -> if (st.drawBy == st.you) "抽到…" else "被抽走…"
                joker && st.drawBy == st.you -> "😱 鬼牌!"
                joker -> "😏 鬼牌送出去了!"
                st.drawBy == st.you && st.drawPair.isNotEmpty() -> "配對!丟掉一對 ✨"
                st.drawBy == st.you -> "沒配到…"
                else -> "被抽走了"
            }
            Text(text, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            if (st.drawBy == st.you && st.drawPair.isNotEmpty() && flip.value >= 0.5f) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { st.drawPair.forEach { CardFace(it, 46.dp) } }
            }
        }
    }
}

private fun Modifier.clip12() = this.then(Modifier.background(Color(0x22000000), RoundedCornerShape(12.dp)))

@Composable
fun RevealOldMaid(vm: GameController, st: StateView) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        delay(250)
        SoundKit.playWin()
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
    val gold = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
            OldMaidHeader(st, vm)
            Spacer(Modifier.height(12.dp))
            Text("👻 ${st.nameOf(st.loserId)} 拿著鬼牌!", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color(0xFFCE93D8))
            if (st.winnerId != null) Text("🏆 ${st.nameOf(st.winnerId)} 最先出完", color = gold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            st.players.filter { it.connected && it.inRound }
                .sortedBy { if (it.place < 0) 99 else it.place }
                .forEach { p ->
                    val lose = p.id == st.loserId
                    val win = p.id == st.winnerId
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)
                        .background(if (win) gold.copy(alpha = 0.2f) else Color(0x40000000), RoundedCornerShape(12.dp))
                        .border(if (win || lose) 2.dp else 0.dp, if (win) gold else if (lose) Color(0xFFCE93D8) else Color.Transparent, RoundedCornerShape(12.dp))
                        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (lose) "👻" else "${p.place + 1}", fontWeight = FontWeight.Black, modifier = Modifier.width(30.dp))
                        Text(p.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        if (lose) CardFace(Cards.JOKER, 26.dp, modifier = Modifier.padding(end = 8.dp))
                        Text("+${p.delta}", fontWeight = FontWeight.Black, fontSize = 18.sp, color = if (p.delta > 0) gold else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("  總分 ${p.score}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            Spacer(Modifier.height(20.dp))
            if (st.amHost) Button({ vm.next() }, Modifier.fillMaxWidth().height(54.dp)) {
                Text(if (st.round >= st.rounds) "看總結果" else "下一局", fontSize = 18.sp)
            } else Text("等房主繼續…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Confetti()
    }
}
