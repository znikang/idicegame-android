package com.znikang.idice

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.znikang.idice.net.GameClient
import com.znikang.idice.net.GameServer
import com.znikang.idice.net.Intent
import com.znikang.idice.net.LanAdvertise
import com.znikang.idice.net.LanDiscovery
import com.znikang.idice.net.Room
import com.znikang.idice.net.StateView

enum class Role { NONE, HOSTING, JOINING, CLIENT }

class GameController(app: Application) : AndroidViewModel(app) {
    var role by mutableStateOf(Role.NONE); private set
    var state by mutableStateOf<StateView?>(null); private set
    var status by mutableStateOf(""); private set
    val rooms = mutableStateListOf<Room>()
    /** e.g. "build 42 (abc1234)" — set by CI; "local" for a local build. */
    val buildInfo: String = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull() ?: ""
    var code by mutableStateOf("")
    var showRules by mutableStateOf(false)   // 玩法說明   // this host's room code

    private var server: GameServer? = null
    private var advertise: LanAdvertise? = null
    private var client: GameClient? = null
    private var discovery: LanDiscovery? = null

    // ---- host ----
    fun host(name: String) {
        leave()
        role = Role.HOSTING
        val s = GameServer(name) { st -> state = st }
        server = s
        val port = s.start()
        code = s.code
        advertise = LanAdvertise(getApplication()).also { it.register(s.code, name, port) }
        status = "房號 ${s.code}，等玩家加入…"
    }

    // ---- browse + join ----
    fun browse() {
        leave()
        role = Role.JOINING
        rooms.clear()
        status = "搜尋同一個 Wi‑Fi 上的房間…"
        discovery = LanDiscovery(getApplication()).also {
            it.start(
                onFound = { r -> if (rooms.none { x -> x.code == r.code }) rooms.add(r) },
                onLost = { name -> rooms.removeAll { it.code == name.removePrefix("iDice-") } },
            )
        }
    }

    fun join(room: Room, name: String) {
        discovery?.stop(); discovery = null
        status = "連線到 ${room.hostName} 的房間…"
        client = GameClient(room.host, room.port, name,
            onState = { st -> state = st; status = "" },
            onClosed = { if (role == Role.CLIENT || role == Role.JOINING) { status = "連線中斷"; role = Role.NONE; state = null } },
        ).also { it.connect() }
        role = Role.CLIENT
    }

    // ---- actions (routed to host engine or sent to host) ----
    private fun send(line: String) {
        when (role) {
            Role.HOSTING -> server?.hostIntent(line)
            Role.CLIENT -> client?.send(line)
            else -> {}
        }
    }

    fun setRounds(n: Int) = send(Intent.rounds(n))
    fun startGame() = send(Intent.start())
    fun roll() = send(Intent.roll())
    fun call(k: Int) = send(Intent.call(k))
    fun regret() = send(Intent.regret())
    fun take(idx: List<Int>) = send(Intent.take(idx))
    fun next() = send(Intent.next())
    fun restart() = send(Intent.restart())

    /** Shake: roll your dice if you still need to; otherwise use your once-per-局 re-roll as caller. */
    fun shakeRoll() {
        val st = state ?: return
        val me = st.me ?: return
        if (role != Role.HOSTING && role != Role.CLIENT) return
        if (st.phase != com.znikang.idice.game.Phase.ROLLING || st.pendingCall != null) return
        if (me.needsRoll) roll()
        else if (st.amCaller && st.allRolled && !me.usedRegret) regret()
    }

    fun leave() {
        advertise?.stop(); advertise = null
        server?.stop(); server = null
        client?.stop(); client = null
        discovery?.stop(); discovery = null
        rooms.clear()
        state = null; code = ""; status = ""
        role = Role.NONE
    }

    override fun onCleared() { leave() }
}
