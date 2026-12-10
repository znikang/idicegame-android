package com.znikang.idice.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.znikang.idice.GameController
import com.znikang.idice.SoundKit
import com.znikang.idice.game.BIGTWO_MAX
import com.znikang.idice.game.BigTwo
import com.znikang.idice.game.Cards
import com.znikang.idice.game.Mode
import com.znikang.idice.net.PlayerView
import com.znikang.idice.net.StateView
import kotlinx.coroutines.delay

private val RedSuit = Color(0xFFD32F2F)
private val BlackSuit = Color(0xFF1C2333)

/** A playing card face: rank + suit in the corner, a big suit in the middle. */
@Composable
fun CardFace(card: Int, width: Dp, selected: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (Cards.isRed(card)) RedSuit else BlackSuit
    val gold = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(width * 0.14f)
    if (card == Cards.JOKER) {
        Box(
            modifier.size(width, width * 1.42f)
                .shadow(if (selected) 8.dp else 2.dp, shape)
                .background(Color(0xFFF3E8FF), shape)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) gold else Color(0xFF7B3FC4), shape),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🃏", fontSize = (width.value * 0.5f).sp, lineHeight = (width.value * 0.55f).sp)
                Text("鬼", color = Color(0xFF7B3FC4), fontWeight = FontWeight.Black, fontSize = (width.value * 0.28f).sp, lineHeight = (width.value * 0.3f).sp)
            }
        }
        return
    }
    Box(
        modifier.size(width, width * 1.42f)
            .shadow(if (selected) 8.dp else 2.dp, shape)
            .background(if (selected) Color(0xFFFFF6DC) else Color.White, shape)
            .border(if (selected) 2.5.dp else 0.5.dp, if (selected) gold else Color(0x33000000), shape)
    ) {
        Column(Modifier.padding(start = width * 0.08f, top = width * 0.04f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Cards.RANKS[Cards.rank(card)], color = color, fontWeight = FontWeight.Bold,
                fontSize = (width.value * 0.32f).sp, lineHeight = (width.value * 0.34f).sp, letterSpacing = (-1).sp)
            Text(Cards.SUITS[Cards.suit(card)], color = color, fontSize = (width.value * 0.26f).sp, lineHeight = (width.value * 0.28f).sp)
        }
        Text(Cards.SUITS[Cards.suit(card)], color = color, fontSize = (width.value * 0.55f).sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = width * 0.08f, bottom = width * 0.02f))
    }
}

/** The back of a card: wine red with a gold frame and lattice. */
@Composable
fun CardBack(width: Dp) {
    val gold = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(width * 0.14f)
    Box(Modifier.size(width, width * 1.42f).shadow(2.dp, shape).background(Color(0xFF6B1A28), shape)
        .border(1.dp, Color.White.copy(alpha = 0.8f), shape)) {
        Canvas(Modifier.fillMaxSize().padding(width * 0.1f)) {
            drawRect(gold.copy(alpha = 0.8f), style = Stroke(1.dp.toPx()))
            val step = size.width / 3
            var x = -size.height
            while (x < size.width + size.height) {
                drawLine(gold.copy(alpha = 0.35f), Offset(x, 0f), Offset(x + size.height, size.height))
                drawLine(gold.copy(alpha = 0.35f), Offset(x + size.height, 0f), Offset(x, size.height))
                x += step
            }
        }
    }
}

/** Host's game picker in the lobby. */
@Composable
fun ModePicker(vm: GameController, st: StateView) {
    if (st.amHost) {
        Text("玩什麼", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(st.mode == Mode.DICE, { vm.setMode(Mode.DICE) }, { Text("🎲 骰子") })
            FilterChip(st.mode == Mode.BIGTWO, { vm.setMode(Mode.BIGTWO) }, { Text("🃏 大老二 2–4 人") })
            FilterChip(st.mode == Mode.OLDMAID, { vm.setMode(Mode.OLDMAID) }, { Text("👻 抽鬼牌") })
            FilterChip(st.mode == Mode.LIAR, { vm.setMode(Mode.LIAR) }, { Text("🗣️ 吹牛") })
        }
        Spacer(Modifier.height(16.dp))
    } else {
        Text("遊戲:" + modeLabel(st.mode), fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun OpponentChip(p: PlayerView, isTurn: Boolean) {
    val gold = MaterialTheme.colorScheme.primary
    Column(
        Modifier.width(92.dp)
            .background(if (isTurn) gold.copy(alpha = 0.22f) else Color(0x40000000), RoundedCornerShape(12.dp))
            .border(if (isTurn) 2.dp else 0.dp, if (isTurn) gold else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text((if (p.bot) "🤖 " else if (p.host) "👑 " else "") + p.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardBack(18.dp)
            Text(" × ${p.count}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
        Text(when { isTurn -> "出牌中…"; p.passed -> "過"; else -> " " }, fontSize = 12.sp,
            color = if (isTurn) gold else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Header line used on 大老二 screens. */
@Composable
private fun BigTwoHeader(st: StateView, vm: GameController) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("房號 ${st.code}・🃏 大老二", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("第 ${st.round} / ${st.rounds} 局", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ vm.showRules = true }) { Text("說明") }
        TextButton({ vm.leave() }) { Text("離開") }
    }
}

@Composable
fun PlayBigTwo(vm: GameController, st: StateView) {
    val me = st.me
    val gold = MaterialTheme.colorScheme.primary
    var bySuit by remember { mutableStateOf(false) }
    val hand = (me?.cards ?: emptyList()).let { h -> if (bySuit) h.sortedWith(compareBy({ Cards.suit(it) }, { it })) else h.sorted() }
    var sel by remember { mutableStateOf(setOf<Int>()) }
    var hintIdx by remember { mutableIntStateOf(0) }
    val last = if (st.lastCards.isEmpty()) null else BigTwo.classify(st.lastCards)
    LaunchedEffect(hand.toSet()) { sel = sel.intersect(hand.toSet()) }
    LaunchedEffect(st.lastCards, st.turnId) { hintIdx = 0 }
    LaunchedEffect(st.lastCards) { if (st.lastCards.isNotEmpty()) SoundKit.playCard() }

    val combo = BigTwo.classify(sel.toList())
    val canPlay = st.amTurn && combo != null && (st.must == null || st.must in combo.cards) && (last == null || combo.beats(last))

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        BigTwoHeader(st, vm)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            st.players.filter { it.connected && it.inRound && it.id != st.you }.forEach { OpponentChip(it, it.id == st.turnId) }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                last != null -> "${st.nameOf(st.lastBy)} 出了 ${st.lastKind ?: ""}"
                st.must != null -> "${st.nameOf(st.turnId)} 先出,要包含 ${Cards.name(st.must)}"
                else -> "${st.nameOf(st.turnId)} 自由出牌"
            },
            fontWeight = FontWeight.Bold, fontSize = 15.sp,
        )
        Spacer(Modifier.height(6.dp))
        FeltTray(spacing = 4.dp, vertical = 22.dp) {
            if (st.lastCards.isEmpty()) Text("(桌上沒有牌)", color = Color.White.copy(alpha = 0.6f), modifier = Modifier.height(64.dp).wrapContentHeight())
            else st.lastCards.sorted().forEach { CardFace(it, 46.dp) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                st.spectating -> "本局觀戰中,下一局自動加入"
                st.amTurn -> if (last == null) "輪到你了:自由出牌" else "輪到你了:出更大的 ${last.kind.label},或按「過」"
                else -> "等 ${st.nameOf(st.turnId)} 出牌…"
            },
            color = if (st.amTurn) gold else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.weight(1f))
        if (me != null && !st.spectating) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("我的牌(${hand.size})", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton({ bySuit = !bySuit }) { Text(if (bySuit) "依點數排" else "依花色排") }
            }
            HandFan(hand, sel) { c -> sel = if (c in sel) sel - c else sel + c }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val legal = BigTwo.legalPlays(hand, last, st.must)
                    if (legal.isNotEmpty()) { sel = legal[hintIdx % legal.size].cards.toSet(); hintIdx++ }
                }, Modifier.weight(1f).height(50.dp), enabled = st.amTurn) { Text("提示") }
                OutlinedButton({ vm.pass(); sel = emptySet() }, Modifier.weight(1f).height(50.dp),
                    enabled = st.amTurn && last != null) { Text("過") }
                Button({ vm.play(sel.toList()); sel = emptySet() }, Modifier.weight(1.4f).height(50.dp), enabled = canPlay) {
                    Text(if (combo != null && sel.isNotEmpty()) "出 ${combo.kind.label}" else "出牌", fontSize = 16.sp)
                }
            }
        }
    }
}

/** My cards, overlapped to fit the width; tapped cards rise. */
@Composable
private fun HandFan(hand: List<Int>, sel: Set<Int>, onTap: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(96.dp)) {
        val cw = 48.dp
        val n = hand.size
        val step = if (n <= 1) 0.dp else minOf(cw * 0.78f, (maxWidth - cw) / (n - 1))
        val src = remember { MutableInteractionSource() }
        hand.forEachIndexed { i, c ->
            val up by animateDpAsState(if (c in sel) 0.dp else 18.dp, spring(0.6f, Spring.StiffnessMedium), label = "up")
            CardFace(c, cw, c in sel, Modifier.offset(x = step * i, y = up).clickable(src, null) { onTap(c) })
        }
    }
}

@Composable
fun RevealBigTwo(vm: GameController, st: StateView) {
    val view = LocalView.current
    LaunchedEffect(Unit) {
        delay(250)
        SoundKit.playWin()
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }
    val gold = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
            BigTwoHeader(st, vm)
            Spacer(Modifier.height(12.dp))
            Text("🏆 ${st.nameOf(st.winnerId)} 先出完了!", fontSize = 22.sp, fontWeight = FontWeight.Black, color = gold)
            Spacer(Modifier.height(14.dp))
            st.players.filter { it.connected && it.inRound }.sortedByDescending { it.delta }.forEach { p ->
                val win = p.id == st.winnerId
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)
                    .background(if (win) gold.copy(alpha = 0.2f) else Color(0x40000000), RoundedCornerShape(12.dp))
                    .border(if (win) 2.dp else 0.dp, if (win) gold else Color.Transparent, RoundedCornerShape(12.dp))
                    .padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((if (win) "🏆 " else "") + p.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text((if (p.delta > 0) "+" else "") + p.delta, fontWeight = FontWeight.Black, fontSize = 18.sp,
                            color = if (p.delta >= 0) gold else Color(0xFFFF8A80))
                        Text("  總分 ${p.score}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    val left = p.cards ?: emptyList()
                    if (left.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("剩 ${left.size} 張", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                            left.sorted().forEach { CardFace(it, 30.dp) }
                        }
                    }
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

fun modeLabel(m: Mode) = when (m) { Mode.DICE -> "🎲 骰子"; Mode.BIGTWO -> "🃏 大老二"; Mode.OLDMAID -> "👻 抽鬼牌"; Mode.LIAR -> "🗣️ 吹牛" }

/** Lobby helper: can the host start the chosen game with this many players? */
fun bigTwoStartHint(st: StateView): String? {
    val n = st.players.count { it.connected }
    return when {
        st.mode == Mode.BIGTWO && n > BIGTWO_MAX -> "大老二最多 $BIGTWO_MAX 人,請移除一些玩家"
        n < 2 -> "至少要 2 位玩家才能開始,等其他人加入…"
        else -> null
    }
}
