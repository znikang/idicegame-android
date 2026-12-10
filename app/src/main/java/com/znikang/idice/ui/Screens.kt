package com.znikang.idice.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.znikang.idice.GameController
import com.znikang.idice.Role
import com.znikang.idice.SoundKit
import com.znikang.idice.game.MAX_TAKE
import com.znikang.idice.game.MAX_PLAYERS
import com.znikang.idice.game.Phase
import com.znikang.idice.net.PlayerView
import com.znikang.idice.net.Room
import com.znikang.idice.net.StateView
import com.znikang.idice.net.GAME_VERSION
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
fun GameScreen(vm: GameController, name: String, onName: (String) -> Unit) {
    val st = vm.state
    if (vm.showRules) { Rules { vm.showRules = false }; return }
    val scan = rememberScanner { raw -> vm.joinFromText(raw, name.ifBlank { "玩家" }) }
    when {
        vm.role == Role.NONE -> Home(name, onName, { vm.host(name.ifBlank { "房主" }) }, { vm.browse() }, vm.buildInfo, scan, vm.status) { vm.showRules = true }
        vm.role == Role.JOINING -> RoomList(vm.rooms, vm.status, { vm.join(it, name.ifBlank { "玩家" }) }, { vm.leave() }, scan)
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
private fun Home(name: String, onName: (String) -> Unit, onHost: () -> Unit, onJoin: () -> Unit, build: String,
                 onScan: () -> Unit, status: String, onRules: () -> Unit) {
    Centered {
        Text("🎲 骰子對戰", fontSize = 36.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        Text("同一個 Wi‑Fi 就能一起玩・拿出比牌", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(32.dp))
        OutlinedTextField(name, onName, label = { Text("你的名字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        Button(onHost, Modifier.fillMaxWidth().height(56.dp)) { Text("開房間（當房主）", fontSize = 18.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onJoin, Modifier.fillMaxWidth().height(56.dp)) { Text("找房間加入", fontSize = 18.sp) }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onScan, Modifier.fillMaxWidth().height(56.dp)) { Text("📷 掃描 QR 加入", fontSize = 18.sp) }
        if (status.isNotEmpty()) Text(status, color = Color(0xFFFF8A80), fontSize = 14.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(8.dp))
        TextButton(onRules) { Text("📖 玩法說明", fontSize = 16.sp) }
        Spacer(Modifier.height(20.dp))
        Text("版本 v$GAME_VERSION・Android $build", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

@Composable
private fun RoomList(rooms: List<Room>, status: String, onJoin: (Room) -> Unit, onBack: () -> Unit, onScan: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("← 返回") }
            Spacer(Modifier.weight(1f))
            TextButton(onScan) { Text("📷 掃描 QR") }
        }
        Text("附近的房間", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        if (rooms.isEmpty()) Box(Modifier.fillMaxWidth().padding(top = 40.dp), Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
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
            if (st.phase != Phase.LOBBY) Text("第 ${st.round} / ${st.rounds} 局・還有 ${st.remaining} 顆要拿出",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        TextButton({ vm.showRules = true }) { Text("說明") }
        TextButton({ vm.leave() }) { Text("離開") }
    }
    if (st.hostVer != GAME_VERSION) {
        Text("⚠ 版本不同:房主${if (st.hostVer.isEmpty()) "是舊版" else " v" + st.hostVer},你 v$GAME_VERSION。請大家都更新到最新版,否則可能不同步。",
            color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun Lobby(vm: GameController, st: StateView) {
    val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    val askHotspot = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) vm.startHotspot() else vm.hotspotDenied()
    }
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState())) {
        Header(st, vm)
        if (st.amHost) {
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val inv = vm.invite
                if (inv != null) {
                    QrImage(inv.toUri(), 200.dp)
                    Spacer(Modifier.height(8.dp))
                    Text("其他人用 App 或相機掃這個 QR code 就能加入", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    if (inv.ssid != null) Text("手機熱點「${inv.ssid}」 密碼 ${inv.pass}",
                        color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                } else Text("取得網路位址中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (inv?.ssid == null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton({ askHotspot.launch(perms) }) { Text("沒有 Wi-Fi?開手機熱點一起玩") }
                }
                if (vm.hotspotStatus.isNotEmpty()) Text(vm.hotspotStatus, fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("玩家（${st.players.count { it.connected }}）", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        st.players.filter { it.connected }.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (it.host) "👑" else if (it.bot) "🤖" else "🎲", fontSize = 18.sp)
                Spacer(Modifier.width(10.dp))
                Text(it.name + (if (it.id == st.you) "（你）" else ""), fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (it.bot) {
                    if (st.amHost) TextButton({ vm.removeBot(it.id) }) { Text("移除", fontSize = 13.sp) }
                } else {
                    val same = it.ver == st.hostVer
                    Text(if (it.ver.isEmpty()) "舊版" else "v${it.ver}", fontSize = 12.sp,
                        color = if (same) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFF8A80))
                }
            }
        }
        if (st.amHost && st.players.count { it.connected } < MAX_PLAYERS) {
            OutlinedButton({ vm.addBot() }) { Text("＋ 加電腦玩家") }
            Text("一個人也能玩:加電腦玩家當對手。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(20.dp))
        if (st.amHost) {
            Text("幾局分勝負", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5, 10).forEach { n -> FilterChip(st.rounds == n, { vm.setRounds(n) }, { Text("$n 局") }) }
            }
            Spacer(Modifier.height(16.dp))
            val enough = st.players.count { it.connected } >= 2
            if (!enough) Text("至少要 2 位玩家才能開始,等其他人加入…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Button({ vm.startGame() }, Modifier.fillMaxWidth().height(56.dp), enabled = enough) { Text("開始遊戲", fontSize = 18.sp) }
        } else Text("等房主開始…", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Play(vm: GameController, st: StateView) {
    val me = st.me
    val picks = remember { mutableStateListOf<Int>() }
    val stepKey = "${st.round}-${st.remaining}-${st.pendingCall ?: -1}"
    val myDiceKey = (me?.dice?.joinToString(",") ?: "") + "#${st.round}"
    LaunchedEffect(stepKey) { picks.clear() }
    LaunchedEffect(myDiceKey) { if (me != null && !me.needsRoll && me.dice.any { it in 1..6 }) SoundKit.playRoll() }

    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        Header(st, vm)
        Spacer(Modifier.height(14.dp))
        // banner
        if (st.pendingCall == null && !st.allRolled) {
            if (me?.needsRoll == true) Text("搖手機或按「擲骰」", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            else Text("等其他人擲骰…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp)
        } else if (st.pendingCall == null) {
            if (st.amCaller) Text("輪到你喊:要大家拿出幾顆?", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            else Text("等 ${st.callerName} 喊要拿出幾顆…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp)
        } else Text("${st.callerName} 喊拿出 ${st.pendingCall} 顆", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Spacer(Modifier.height(14.dp))

        if (st.spectating) {
            Text("本局觀戰中,下一局自動加入", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        } else if (me != null) {
            val k = st.pendingCall ?: 0
            FeltTray(spacing = 8.dp, vertical = 24.dp) {
                me.dice.forEachIndexed { i, v ->
                    val selectable = st.pendingCall != null && !me.stepped && !me.taken[i]
                    AnimatedDie(v, size = 48, selected = picks.contains(i), enabled = selectable, taken = me.taken[i], delayMs = i * 70, haptic = true) {
                        if (picks.contains(i)) picks.remove(i) else if (picks.size < k) picks.add(i)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // my actions
            if (st.pendingCall == null && me.needsRoll) {
                Button({ vm.roll() }, Modifier.fillMaxWidth().height(56.dp)) { Text("🎲 擲骰（或搖手機）", fontSize = 18.sp) }
            } else if (st.pendingCall == null) {
                if (st.amCaller && st.allRolled) {
                    if (!me.usedRegret) {
                        OutlinedButton({ vm.regret() }, Modifier.fillMaxWidth()) {
                            Text("骰得不好?搖手機或點這裡重擲一次（整局限一次）")
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Text("喊要大家拿出幾顆(每次最多 $MAX_TAKE 顆):", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..minOf(MAX_TAKE, st.remaining)).forEach { n -> Button({ vm.call(n) }) { Text("$n 顆") } }
                    }
                }
            } else if (me.stepped) {
                Text("已拿出,等其他人…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Button({ vm.take(picks.toList()); picks.clear() }, Modifier.fillMaxWidth().height(50.dp),
                    enabled = picks.size == k) { Text("拿出這 ${picks.size} 顆", fontSize = 17.sp) }
            }
        }

        Spacer(Modifier.height(16.dp))
        Divider()
        Spacer(Modifier.height(10.dp))
        Text("其他玩家", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        st.players.filter { it.connected && it.inRound && it.id != st.you }.forEach { p ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (p.host) "👑 " else "") + p.name + (if (p.id == st.callerId) "・喊" else ""),
                        Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    if (st.pendingCall == null && p.needsRoll) Text("…尚未擲骰",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    if (st.pendingCall != null) Text(if (p.stepped) "✅ 已拿出" else "…選擇中",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                FeltTray(rim = 4.dp, spacing = 6.dp, vertical = 12.dp) {
                    p.dice.forEachIndexed { i, v -> AnimatedDie(v, size = 34, taken = p.taken.getOrElse(i) { false }, animateOnAppear = false, delayMs = i * 40, rollKey = p.rolls) }
                }
            }
        }
    }
}

@Composable
private fun Reveal(vm: GameController, st: StateView) {
    val ranked = st.players.filter { it.connected && it.inRound }.sortedByDescending { it.rank * 1_000_000 + it.dice.sum() }
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        Header(st, vm)
        Spacer(Modifier.height(12.dp))
        Text(if (st.tie) "平手！" else "這局贏家:" + (st.players.firstOrNull { it.id == st.winnerId }?.name ?: ""),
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
            FeltTray(rim = 4.dp, spacing = 6.dp, vertical = 12.dp) {
                p.dice.forEach { Die(it, size = 40) }
            }
        }
    }
}

@Composable
private fun Over(vm: GameController, st: StateView) {
    val champ = st.players.firstOrNull { it.id == st.championId }
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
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

/** Opens Google's QR scanner (no camera permission needed) and hands back the raw text. */
@Composable
private fun rememberScanner(onResult: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(onResult)
    return remember(ctx) {
        {
            val opts = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
            GmsBarcodeScanning.getClient(ctx, opts).startScan()
                .addOnSuccessListener { b -> b.rawValue?.let { latest(it) } }
        }
    }
}
