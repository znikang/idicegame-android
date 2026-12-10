package com.znikang.idice.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** A player's connection to the host: sends intents, receives state. */
class GameClient(
    private val host: InetAddress,
    private val port: Int,
    private val name: String,
    private val onState: (StateView) -> Unit,
    private val onClosed: () -> Unit,
    /** Set when joining over a specific network (the host's phone hotspot). */
    private val factory: javax.net.SocketFactory? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var out: OutputStream? = null
    private var socket: Socket? = null

    fun connect() {
        scope.launch {
            val s = factory?.createSocket() ?: Socket()
            runCatching { s.connect(InetSocketAddress(host, port), 5000) }
                .onFailure { onClosed(); return@launch }
            socket = s
            out = s.getOutputStream()
            send(Intent.join(name))
            runCatching {
                val reader = s.getInputStream().bufferedReader()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    parseState(line)?.let { onState(it) }
                }
            }
            onClosed()
            runCatching { s.close() }
        }
    }

    fun send(line: String) {
        scope.launch {
            runCatching { out?.write((line + "\n").toByteArray()); out?.flush() }
        }
    }

    fun stop() {
        runCatching { socket?.close() }
        scope.cancel()
    }
}
