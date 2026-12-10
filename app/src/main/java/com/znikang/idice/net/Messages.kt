package com.znikang.idice.net

import com.znikang.idice.game.DICE
import com.znikang.idice.game.Game
import com.znikang.idice.game.Phase
import com.znikang.idice.game.Poker
import org.json.JSONArray
import org.json.JSONObject

/** Newline-delimited JSON over TCP, byte-for-byte compatible with the iOS client/host. */

/** Game/protocol version — bump on every rule or protocol change; must match on iOS. */
const val GAME_VERSION = "1.9"

fun Game.toJson(you: String): String {
    val o = JSONObject()
    o.put("t", "state")
    o.put("code", code)
    o.put("phase", phase.name)
    o.put("rounds", rounds)
    o.put("round", round)
    o.put("dice", DICE)
    o.put("you", you)
    o.put("hostId", hostId)
    o.put("tie", tie)
    o.put("remaining", remaining)
    o.put("ver", GAME_VERSION)
    winnerId?.let { o.put("winnerId", it) }
    championId?.let { o.put("championId", it) }
    callerId?.let { o.put("callerId", it) }
    pendingCall?.let { o.put("pendingCall", it) }
    val arr = JSONArray()
    for (p in players) {
        val j = JSONObject()
        j.put("id", p.id); j.put("name", p.name); j.put("wins", p.wins)
        j.put("connected", p.connected); j.put("host", p.isHost); j.put("bot", p.isBot)
        // Hidden information: you see your own dice; others' dice show only once taken out
        // (and only after the whole step is done). -1 = rolled but covered, 0 = not rolled yet.
        val all = phase == Phase.REVEAL || phase == Phase.OVER || p.id == you
        val open = BooleanArray(DICE) { i -> all || (p.taken[i] && !(pendingCall != null && i in p.stepPicks)) }
        j.put("dice", JSONArray(List(DICE) { i -> if (open[i]) p.dice[i] else if (p.dice[i] == 0) 0 else -1 }))
        j.put("taken", JSONArray(List(DICE) { i -> if (p.taken[i] && open[i]) 1 else 0 }))
        j.put("rolls", p.rolls)
        j.put("ver", p.version)
        j.put("stepped", p.steppedThisCall); j.put("usedRegret", p.usedRegret); j.put("needsRoll", p.needsRoll); j.put("inRound", p.inRound)
        if (phase == Phase.REVEAL || phase == Phase.OVER) {
            val h = Poker.eval(p.dice)
            j.put("hand", h.name); j.put("rank", h.rank)
        }
        arr.put(j)
    }
    o.put("players", arr)
    return o.toString()
}

data class PlayerView(
    val id: String, val name: String, val wins: Int, val connected: Boolean, val host: Boolean, val bot: Boolean,
    val dice: List<Int>, val taken: List<Boolean>, val stepped: Boolean, val usedRegret: Boolean, val needsRoll: Boolean, val inRound: Boolean, val rolls: Int, val ver: String,
    val hand: String?, val rank: Int,
) {
    val takenCount get() = taken.count { it }
}

data class StateView(
    val code: String, val phase: Phase, val rounds: Int, val round: Int, val dice: Int,
    val you: String, val hostId: String, val winnerId: String?, val championId: String?,
    val callerId: String?, val pendingCall: Int?, val remaining: Int,
    val tie: Boolean, val players: List<PlayerView>, val hostVer: String,
) {
    val me get() = players.firstOrNull { it.id == you }
    val amHost get() = you == hostId
    val amCaller get() = you == callerId
    val allRolled get() = players.filter { it.connected && it.inRound }.all { !it.needsRoll }
    val spectating get() = phase != Phase.LOBBY && me?.inRound == false
    val callerName get() = players.firstOrNull { it.id == callerId }?.name ?: ""
}

fun parseState(line: String): StateView? {
    val o = runCatching { JSONObject(line) }.getOrNull() ?: return null
    if (o.optString("t") != "state") return null
    val ps = mutableListOf<PlayerView>()
    val arr = o.optJSONArray("players") ?: JSONArray()
    for (i in 0 until arr.length()) {
        val j = arr.getJSONObject(i)
        val da = j.optJSONArray("dice")
        val dice = if (da == null) emptyList() else (0 until da.length()).map { da.getInt(it) }
        val ta = j.optJSONArray("taken")
        val taken = if (ta == null) List(dice.size) { false } else (0 until ta.length()).map { ta.getInt(it) != 0 }
        ps.add(
            PlayerView(
                j.getString("id"), j.getString("name"), j.optInt("wins"),
                j.optBoolean("connected", true), j.optBoolean("host"), j.optBoolean("bot"),
                dice, taken, j.optBoolean("stepped"), j.optBoolean("usedRegret"), j.optBoolean("needsRoll"), j.optBoolean("inRound", true), j.optInt("rolls"), j.optString("ver"),
                j.optString("hand").ifEmpty { null }, j.optInt("rank", -1),
            )
        )
    }
    return StateView(
        o.optString("code"), Phase.valueOf(o.optString("phase", "LOBBY")),
        o.optInt("rounds"), o.optInt("round"), o.optInt("dice", DICE),
        o.optString("you"), o.optString("hostId"),
        o.optString("winnerId").ifEmpty { null }, o.optString("championId").ifEmpty { null },
        o.optString("callerId").ifEmpty { null },
        if (o.has("pendingCall")) o.optInt("pendingCall") else null,
        o.optInt("remaining", DICE),
        o.optBoolean("tie"), ps, o.optString("ver"),
    )
}

object Intent {
    fun join(name: String) = JSONObject().put("t", "join").put("name", name).put("ver", GAME_VERSION).toString()
    fun rounds(n: Int) = JSONObject().put("t", "rounds").put("n", n).toString()
    fun start() = JSONObject().put("t", "start").toString()
    fun next() = JSONObject().put("t", "next").toString()
    fun restart() = JSONObject().put("t", "restart").toString()
    fun addBot() = JSONObject().put("t", "addBot").toString()
    fun removeBot(id: String) = JSONObject().put("t", "removeBot").put("id", id).toString()
    fun roll() = JSONObject().put("t", "roll").toString()
    fun call(k: Int) = JSONObject().put("t", "call").put("k", k).toString()
    fun regret() = JSONObject().put("t", "regret").toString()
    fun take(idx: List<Int>) = JSONObject().put("t", "take").put("idx", JSONArray(idx)).toString()
}
