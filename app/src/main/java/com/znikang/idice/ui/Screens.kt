package com.znikang.idice.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.znikang.idice.GameController
import com.znikang.idice.Role
import com.znikang.idice.game.MAX_REROLL
import com.znikang.idice.game.Phase
import com.znikang.idice.net.PlayerView
import com.znikang.idice.net.Room
import com.znikang.idice.net.StateView

@Composable
fun GameScreen(vm: GameController, name: String, onName: (String) -> Unit) {
    val st = vm.state
    when {
        vm.role == Role.NONE -> HomeScreen(name, onName, { vm.host(name.ifBlank { "房主" }) }, { vm.browse() })
        vm.role == Role.JOINING -> RoomList(vm.rooms, vm.status, { vm.join(it, name.ifBlank { "玩家" }) }, { vm.leave() })
        st == null -> Centered { Text(vm.status.ifBlank { "連線中…" }) }
        st.phase == Phase.LOBBY -> Lobby(vm, st)
        st.phase == Phase.ROLLING -> Play(vm, st)
        st.phase == Phase.REVEAL -> Reveal(vm, st)
        st.phase == Phase.OVER -> Over(vm, st)
    }
}

@Composable private fun Centered(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally, content = content)

@Composable
private fun HomeScreen(name: String, onName: (String) -> Unit, onHost: () -> Unit, onJoin: () -> Unit) {
    Centered {
        Text("🎲 骰子對戰", fontSize = 34.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(6.dp))
        Text("同一個 Wi‑Fi 就能一起玩・撲克骰", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(name, onName, label = { Text("你的名字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        Button(onHost, Modifier.fillMaxWidth().height(56.dp)) { Text("開房間（當房主）", fontSize = 18.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onJoin, Modifier.fillMaxWidth().height(56.dp)) { Text("找房間加入", fontSize = 18.sp) }
    }
}

@Composable
private fun RoomList(rooms: List<Room>, status: String, onJoin: (Room) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        TextButton(onBack) { Text("← 返回") }
        Text("附近的房間", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        if (rooms.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
        }
        rooms.forEach { r ->
            Card(onClick = { onJoin(r) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${r.hostName} 的房間", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("房號 ${r.code}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    Text("加入 →", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable private fun Header(st: StateView, vm: GameController) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("房號 ${st.code}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (st.phase != Phase.LOBBY) Text("第 ${st.round} / ${st.rounds} 局",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ vm.leave() }) { Text("離開") }
    }
}

@Composable
private fun Lobby(vm: GameController, st: StateView) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Header(st, vm)
        Spacer(Modifier.height(16.dp))
        Text("玩家（${st.players.count { it.connected }}）", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        st.players.filter { it.connected }.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (it.host) "👑" else "🎲", fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                Text(it.name + (if (it.id == st.you) "（你）" else ""), fontSize = 17.sp)
            }
        }
        Spacer(Modifier.weight(1f))
        if (st.amHost) {
            Text("幾局分勝負", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10).forEach { n ->
                    FilterChip(st.rounds == n, { vm.setRounds(n) }, { Text("$n 局") })
                }
            }
            Spacer(Modifier.height(16.dp))
            Button({ vm.startGame() }, Modifier.fillMaxWidth().height(56.dp),
                enabled = st.players.count { it.connected } >= 1) { Text("開始遊戲", fontSize = 18.sp) }
        } else {
            Text("等房主開始…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Play(vm: GameController, st: StateView) {
    val me = st.me
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState())) {
        Header(st, vm)
        Spacer(Modifier.height(16.dp))
        // other players' status
        st.players.filter { it.connected && it.id != st.you }.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text((if (it.host) "👑 " else "") + it.name, Modifier.weight(1f))
                Text(if (it.locked) "✅ 完成" else "🎲 擲骰中…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(20.dp))

        if (me == null || me.dice == null) { Text("準備中…"); return@Column }
        val dice = me.dice!!
        val reroll = remember { mutableStateListOf<Int>() }
        LaunchedEffect(me.rollsLeft, st.round) { reroll.clear() }

        Text(
            if (me.locked) "已完成，等其他人"
            else "點骰子選要重擲的（最多 $MAX_REROLL 顆），剩 ${me.rollsLeft} 次重擲",
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            dice.forEachIndexed { i, v ->
                AnimatedDie(v, size = 56, selected = reroll.contains(i), enabled = !me.locked && me.rollsLeft > 0) {
                    if (reroll.contains(i)) reroll.remove(i)
                    else if (reroll.size < MAX_REROLL) reroll.add(i)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        me.hand?.let { Text("目前：$it", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(24.dp))
        if (!me.locked) {
            Button({ vm.roll(reroll.toList()); reroll.clear() },
                Modifier.fillMaxWidth().height(52.dp),
                enabled = me.rollsLeft > 0 && reroll.isNotEmpty()) {
                Text("重擲選中的 ${reroll.size} 顆", fontSize = 17.sp)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton({ vm.done() }, Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (me.rollsLeft == 0) "完成" else "就這手，完成", fontSize = 17.sp)
            }
        }
    }
}

@Composable
private fun Reveal(vm: GameController, st: StateView) {
    val ranked = st.players.filter { it.connected }.sortedByDescending { it.rank * 1_000_000 + (it.dice?.sum() ?: 0) }
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState())) {
        Header(st, vm)
        Spacer(Modifier.height(12.dp))
        Text(if (st.tie) "平手！" else "這局贏家：" + (st.players.firstOrNull { it.id == st.winnerId }?.name ?: ""),
            fontSize = 22.sp, fontWeight = FontWeight.Black,
            color = if (st.tie) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        ranked.forEach { p -> ResultRow(p, p.id == st.winnerId) }
        Spacer(Modifier.height(24.dp))
        if (st.amHost) Button({ vm.next() }, Modifier.fillMaxWidth().height(54.dp)) {
            Text(if (st.round >= st.rounds) "看總結果" else "下一局", fontSize = 18.sp)
        } else Text("等房主繼續…", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ResultRow(p: PlayerView, win: Boolean) {
    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (win) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (win) "🏆 " else "") + p.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(p.hand ?: "", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.dice?.forEach { AnimatedDie(it, size = 40) }
            }
        }
    }
}

@Composable
private fun Over(vm: GameController, st: StateView) {
    val champ = st.players.firstOrNull { it.id == st.championId }
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(st, vm)
        Spacer(Modifier.height(24.dp))
        Text("🏆", fontSize = 54.sp)
        Text(if (champ != null) "${champ.name} 獲勝！" else "平手！", fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        st.players.filter { it.connected }.sortedByDescending { it.wins }.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text((if (it.id == st.championId) "👑 " else "") + it.name, Modifier.weight(1f), fontSize = 17.sp)
                Text("${it.wins} 勝", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(28.dp))
        if (st.amHost) Button({ vm.restart() }, Modifier.fillMaxWidth().height(54.dp)) { Text("再玩一場", fontSize = 18.sp) }
        Spacer(Modifier.height(10.dp))
        OutlinedButton({ vm.leave() }, Modifier.fillMaxWidth().height(54.dp)) { Text("離開") }
    }
}
