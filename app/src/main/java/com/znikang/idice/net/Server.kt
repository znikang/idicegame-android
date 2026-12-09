package com.znikang.idice.net

import com.znikang.idice.game.Game
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The host. Owns the [Game], listens for client sockets, applies their intents and broadcasts
 * the state to everyone (and to the host's own UI via [onState]). All game mutation is
 * serialized on [lock].
 */
class GameServer(val hostName: String, private val onState: (StateView) -> Unit) {
    val code = "%04d".format((0..9999).random())
    val hostId: String = UUID.randomUUID().toString()
    private val game = Game(code, hostId, hostName)
    private val lock = Any()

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
        publish()
        return port
    }

    private fun serve(sock: Socket) {
        var id: String? = null
        runCatching {
            val reader = sock.getInputStream().bufferedReader()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val o = runCatching { JSONObject(line) }.getOrNull() ?: continue
                if (o.optString("t") == "join" && id == null) {
                    id = UUID.randomUUID().toString()
                    clients[id!!] = sock
                    synchronized(lock) { game.join(id!!, o.optString("name").ifBlank { "玩家" }) }
                    publish()
                } else if (id != null) {
                    apply(id!!, o)
                }
            }
        }
        // disconnected
        id?.let {
            clients.remove(it)
            synchronized(lock) { game.setConnected(it, false) }
            publish()
        }
        runCatching { sock.close() }
    }

    /** Apply one intent (from a client id, or the local host). */
    private fun apply(from: String, o: JSONObject) {
        synchronized(lock) {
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
                "start" -> if (from == hostId) game.start()
                "next" -> if (from == hostId) game.next()
                "restart" -> if (from == hostId) game.restart()
            }
        }
        publish()
    }

    // ---- the host acts as a local player, no socket ----
    fun hostIntent(line: String) { apply(hostId, runCatching { JSONObject(line) }.getOrNull() ?: return) }

    private fun publish() {
        // each client sees "you" = their own id; the host UI sees its own view
        for ((cid, sock) in clients) {
            val json = synchronized(lock) { game.toJson(cid) }
            runCatching {
                val w = sock.getOutputStream()
                w.write((json + "\n").toByteArray()); w.flush()
            }
        }
        val mine = synchronized(lock) { game.toJson(hostId) }
        parseState(mine)?.let { onState(it) }
    }

    fun stop() {
        runCatching { server?.close() }
        clients.values.forEach { runCatching { it.close() } }
        clients.clear()
        scope.cancel()
    }
}
