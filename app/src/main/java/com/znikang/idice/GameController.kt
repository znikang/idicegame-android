package com.znikang.idice

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.znikang.idice.net.GameClient
import com.znikang.idice.net.GameServer
import com.znikang.idice.net.Hotspot
import com.znikang.idice.net.Invite
import com.znikang.idice.net.WifiJoiner
import com.znikang.idice.net.localIpv4
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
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
    var showRules by mutableStateOf(false)   // 玩法說明
    /** Host: what the lobby QR code encodes (null until we know our IP). */
    var invite by mutableStateOf<Invite?>(null); private set
    var hotspotStatus by mutableStateOf(""); private set
    private var hostName = ""
    private val hotspot = Hotspot(app)
    private var joiner: WifiJoiner? = null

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
        hostName = name
        refreshInvite()
    }

    /** Rebuild the QR payload from the current IP (and hotspot, if any). */
    private fun refreshInvite(ssid: String? = null, pass: String? = null, sec: String? = null) {
        val s = server ?: return
        viewModelScope.launch(Dispatchers.IO) {
            var ip: String? = null
            repeat(20) {   // the hotspot interface can take a moment to get its address
                ip = localIpv4(hotspot = ssid != null)
                if (ip != null) return@repeat
                delay(250)
            }
            val inv = ip?.let { Invite(it, s.port, s.code, hostName, ssid, pass, sec) }
            launch(Dispatchers.Main) { if (server === s) invite = inv }
        }
    }

    /** Host: open a phone hotspot just for the game and put its Wi-Fi into the QR code. */
    fun startHotspot() {
        if (server == null) return
        hotspotStatus = "正在開熱點…"
        hotspot.start(
            onReady = { ssid, pass, sec -> hotspotStatus = ""; refreshInvite(ssid, pass, sec) },
            onFail = { msg -> hotspotStatus = msg },
        )
    }

    /** A scanned QR / opened link. Returns false (and shows why) if it isn't a room code. */
    fun joinFromText(text: String?, name: String): Boolean {
        val inv = Invite.parse(text)
        if (inv == null) { status = "這不是 i骰子對戰 的房間 QR code"; return false }
        joinInvite(inv, name); return true
    }

    fun hotspotDenied() { hotspotStatus = "沒有權限,無法開熱點" }

    /** Join from a scanned QR code / idice:// link: connect to the host's Wi-Fi first if needed. */
    fun joinInvite(inv: Invite, name: String) {
        leave()
        role = Role.CLIENT
        val ssid = inv.ssid
        if (ssid != null) {
            status = "連到 ${inv.hostName} 的手機熱點「$ssid」…\n跳出視窗時請按「連線」"
            val j = WifiJoiner(getApplication())
            joiner = j
            j.join(ssid, inv.pass ?: "", inv.security,
                onNetwork = { net -> viewModelScope.launch(Dispatchers.Main) { if (joiner === j) connectTo(inv, name, net.socketFactory) } },
                onFail = { msg -> viewModelScope.launch(Dispatchers.Main) { if (joiner === j) { status = msg; role = Role.NONE } } },
            )
        } else connectTo(inv, name, null)
    }

    private fun connectTo(inv: Invite, name: String, factory: javax.net.SocketFactory?) {
        status = "連線到 ${inv.hostName} 的房間…"
        client = GameClient(InetAddress.getByName(inv.host), inv.port, name,
            onState = { st -> state = st; status = "" },
            onClosed = { if (role == Role.CLIENT) { status = if (state == null) "連不上房間(確認和房主在同一個 Wi-Fi)" else "連線中斷"; role = Role.NONE; state = null } },
            factory = factory,
        ).also { it.connect() }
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
    fun addBot() = send(Intent.addBot())
    fun setMode(m: com.znikang.idice.game.Mode) = send(Intent.mode(m))
    fun play(cards: List<Int>) = send(Intent.play(cards))
    fun pass() = send(Intent.pass())
    fun draw(i: Int) = send(Intent.draw(i))
    fun aim(i: Int) = send(Intent.aim(i))
    fun shuffleHand() = send(Intent.shuffle())
    fun emote(e: String) = send(Intent.emote(e))
    fun bid(c: Int, f: Int, z: Boolean) = send(Intent.bid(c, f, z))
    fun openBid() = send(Intent.open())

    // ---- 吹牛 dice cup: shake the phone (or hold the button) to rattle, stop to slam it down ----
    /** True while you're shaking your cup (drives the wobble + rattle). */
    var cupShaking by mutableStateOf(false); private set
    /** Bumps when your cup slams down (drives the thud). */
    var cupSlams by mutableStateOf(0); private set
    private var shakeStart = 0L
    private var lastJolt = 0L
    private var holding = false
    private var slammedRound = -1     // one roll per 局: ignore late jolts after the slam

    private fun cupReady(): Boolean {
        val st = state ?: return false
        return st.phase == com.znikang.idice.game.Phase.PLAYING && st.mode == com.znikang.idice.game.Mode.LIAR &&
            st.me?.needsRoll == true && !st.spectating && st.round != slammedRound
    }

    private fun cupStart() {
        if (cupShaking || !cupReady()) return
        cupShaking = true
        shakeStart = System.currentTimeMillis()
        send(Intent.shaking(true))
        // watcher: when the jolts stop, slam the cup down (or give up if it was just a twitch)
        viewModelScope.launch {
            while (cupShaking) {
                delay(80)
                if (holding) continue
                val now = System.currentTimeMillis()
                if (now - lastJolt > 450) {
                    if (now - shakeStart > 700) cupSlam() else { cupShaking = false; send(Intent.shaking(false)) }
                }
            }
        }
    }

    private fun cupSlam() {
        if (!cupShaking) return
        cupShaking = false
        if (cupReady()) { roll(); cupSlams++; slammedRound = state?.round ?: -1 }
    }

    /** Accelerometer magnitude (in g) from the shake sensor. */
    fun motion(g: Float) {
        if (g < 1.7f || !cupReady()) return
        lastJolt = System.currentTimeMillis()
        cupStart()
    }

    /** Press-and-hold the shake button (no-motion fallback). */
    fun cupHold(down: Boolean) {
        if (down) { holding = true; lastJolt = System.currentTimeMillis(); cupStart() }
        else {
            holding = false
            if (cupShaking) cupSlam() else if (cupReady()) { roll(); cupSlams++; slammedRound = state?.round ?: -1 }
        }
    }
    fun removeBot(id: String) = send(Intent.removeBot(id))

    /** Shake: roll your dice if you still need to; otherwise use your once-per-局 re-roll as caller. */
    fun shakeRoll() {
        val st = state ?: return
        val me = st.me ?: return
        if (role != Role.HOSTING && role != Role.CLIENT) return
        if (st.phase == com.znikang.idice.game.Phase.PLAYING && st.mode == com.znikang.idice.game.Mode.LIAR) return   // the cup handles it (motion)
        if (st.phase != com.znikang.idice.game.Phase.ROLLING || st.pendingCall != null) return
        if (me.needsRoll) roll()
        else if (st.amCaller && st.allRolled && !me.usedRegret) regret()
    }

    fun leave() {
        advertise?.stop(); advertise = null
        server?.stop(); server = null
        client?.stop(); client = null
        discovery?.stop(); discovery = null
        joiner?.stop(); joiner = null
        hotspot.stop()
        invite = null; hotspotStatus = ""
        rooms.clear()
        state = null; code = ""; status = ""
        role = Role.NONE
    }

    override fun onCleared() { leave() }
}
