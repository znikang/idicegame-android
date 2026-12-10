package com.znikang.idice.net

import com.znikang.idice.game.Game
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The host. Owns the [Game], listens for client sockets, applies their intents and broadcasts
 * the state to everyone (and to the host's own UI via [onState]).
 *
 * Every game mutation and every broadcast runs on ONE background thread ([gameThread]), so:
 *  - nothing touches the network from the UI thread (Android forbids it — the host's own
 *    actions like 開始遊戲 used to fail silently there and never reached the other players);
 *  - state changes and the messages that announce them are strictly ordered.
 */
class GameServer(val hostName: String, private val onState: (StateView) -> Unit) {
    val code = "%04d".format((0..9999).random())
    val hostId: String = UUID.randomUUID().toString()
    private val game = Game(code, hostId, hostName).also { it.players[0].version = GAME_VERSION }

    private val exec = Executors.newSingleThreadExecutor { r -> Thread(r, "idice-game") }
    private val gameThread = exec.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: ServerSocket? = null
    private val clients = ConcurrentHashMap<String, Socket>()
    var port: Int = 0; private set

    fun start(): Int {
        val s = ServerSocket(0)
        server = s
        port = s.localPort
        scope.launch {
            while (!s.isClosed) {
                val sock = runCatching { s.accept() }.getOrNull() ?: break
                scope.launch { serve(sock) }
            }
        }
        onGame { }
        return port
    }

    /** Run [block] on the game thread, then broadcast the new state. */
    private fun onGame(block: () -> Unit) {
        scope.launch(gameThread) {
            runCatching(block)
            publish()
        }
    }

    private fun serve(sock: Socket) {
        var id: String? = null
        runCatching {
            sock.tcpNoDelay = true
            val reader = sock.getInputStream().bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                val pid = id
                if (o.optString("t") == "join" && pid == null) {
                    val newId = UUID.randomUUID().toString()
                    id = newId
                    val name = o.optString("name").ifBlank { "玩家" }
                    val ver = o.optString("ver")
                    onGame {
                        clients[newId] = sock
                        game.join(newId, name).version = ver
                    }
                } else if (pid != null) {
                    onGame { apply(pid, o) }
                }
            }
        }
        // disconnected
        id?.let { pid ->
            onGame {
                clients.remove(pid)
                game.setConnected(pid, false)
            }
        }
        runCatching { sock.close() }
    }

    /** Apply one intent (from a client id, or the local host). Game thread only. */
    private fun apply(from: String, o: JSONObject) {
        when (o.optString("t")) {
            "roll" -> game.roll(from)
            "call" -> game.call(from, o.optInt("k"))
            "regret" -> game.regret(from)
            "take" -> {
                val a = o.optJSONArray("idx")
                val idx = if (a == null) emptyList() else (0 until a.length()).map { a.getInt(it) }
                game.take(from, idx)
            }
            "rounds" -> if (from == hostId) game.configureRounds(o.optInt("n"))
            "mode" -> if (from == hostId) game.chooseMode(parseMode(o.optString("m")))
            "draw" -> game.draw(from, o.optInt("i", -1))
            "aim" -> game.aimAt(from, o.optInt("i", -1))
            "shuffle" -> game.shuffleHand(from)
            "emote" -> game.emote(from, o.optString("e"))
            "bid" -> game.bidLiar(from, o.optInt("c"), o.optInt("f"), o.optBoolean("z"))
            "open" -> game.openLiar(from)
            "shaking" -> game.setShaking(from, o.optBoolean("on"))
            "play" -> {
                val a = o.optJSONArray("cards")
                game.play(from, if (a == null) emptyList() else (0 until a.length()).map { a.getInt(it) })
            }
            "pass" -> game.pass(from)
            "start" -> if (from == hostId) game.start()
            "next" -> if (from == hostId) game.next()
            "restart" -> if (from == hostId) game.restart()
            "addBot" -> if (from == hostId) game.addBot()?.version = GAME_VERSION
            "removeBot" -> if (from == hostId) game.removeBot(o.optString("id"))
        }
    }

    /** The host plays as a local player with no socket. Safe to call from the UI thread. */
    fun hostIntent(line: String) {
        val o = runCatching { JSONObject(line) }.getOrNull() ?: return
        onGame { apply(hostId, o) }
    }

    /** Game thread only: send each client its own view, then update the host's UI. */
    private fun publish() {
        for ((cid, sock) in clients) {
            val json = game.toJson(cid)
            runCatching {
                val w = sock.getOutputStream()
                w.write((json + "\n").toByteArray()); w.flush()
            }
        }
        parseState(game.toJson(hostId))?.let { onState(it) }
        scheduleBots()
    }

    /** 電腦玩家: one move after a short, human-ish pause; each move publishes and schedules the next. */
    private var botPending = false
    private fun scheduleBots() {
        if (botPending || !game.botsActive) return
        botPending = true
        scope.launch(gameThread) {
            kotlinx.coroutines.delay(game.botDelayMs())
            botPending = false
            if (game.botMove()) publish()
        }
    }

    fun stop() {
        runCatching { server?.close() }
        clients.values.forEach { runCatching { it.close() } }
        clients.clear()
        scope.cancel()
        exec.shutdown()
    }
}
