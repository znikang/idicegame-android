package com.znikang.idice.net

import com.znikang.idice.game.DICE
import com.znikang.idice.game.Game
import com.znikang.idice.game.Phase
import com.znikang.idice.game.Player
import com.znikang.idice.game.Poker
import org.json.JSONArray
import org.json.JSONObject

/** Newline-delimited JSON over TCP. Host broadcasts the whole state; clients send intents. */

// ---- host -> everyone: the full state (with "you" = the recipient's id) ----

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
    winnerId?.let { o.put("winnerId", it) }
    championId?.let { o.put("championId", it) }
    o.put("tie", tie)
    val arr = JSONArray()
    for (p in players) {
        val j = JSONObject()
        j.put("id", p.id); j.put("name", p.name)
        j.put("wins", p.wins); j.put("locked", p.locked)
        j.put("rollsLeft", p.rollsLeft); j.put("connected", p.connected)
        j.put("host", p.isHost); j.put("rolled", p.hasRolled)
        // Dice + hand are visible once revealed/over, or always to the player themselves.
        val show = phase == Phase.REVEAL || phase == Phase.OVER || p.id == you
        if (p.hasRolled && show) {
            j.put("dice", JSONArray(p.dice.toList()))
            val h = Poker.eval(p.dice)
            j.put("hand", h.name); j.put("rank", h.rank)
        }
        arr.put(j)
    }
    o.put("players", arr)
    return o.toString()
}

// ---- client view (what the UI renders) ----

data class PlayerView(
    val id: String, val name: String, val wins: Int, val locked: Boolean,
    val rollsLeft: Int, val connected: Boolean, val host: Boolean, val rolled: Boolean,
    val dice: List<Int>?, val hand: String?, val rank: Int,
)

data class StateView(
    val code: String, val phase: Phase, val rounds: Int, val round: Int, val dice: Int,
    val you: String, val hostId: String, val winnerId: String?, val championId: String?,
    val tie: Boolean, val players: List<PlayerView>,
) {
    val me get() = players.firstOrNull { it.id == you }
    val amHost get() = you == hostId
}

fun parseState(line: String): StateView? {
    val o = runCatching { JSONObject(line) }.getOrNull() ?: return null
    if (o.optString("t") != "state") return null
    val ps = mutableListOf<PlayerView>()
    val arr = o.optJSONArray("players") ?: JSONArray()
    for (i in 0 until arr.length()) {
        val j = arr.getJSONObject(i)
        val diceArr = j.optJSONArray("dice")
        val dice = diceArr?.let { (0 until it.length()).map { k -> it.getInt(k) } }
        ps.add(
            PlayerView(
                j.getString("id"), j.getString("name"), j.optInt("wins"), j.optBoolean("locked"),
                j.optInt("rollsLeft"), j.optBoolean("connected", true), j.optBoolean("host"),
                j.optBoolean("rolled"), dice, j.optString("hand").ifEmpty { null }, j.optInt("rank", -1),
            )
        )
    }
    return StateView(
        o.optString("code"), Phase.valueOf(o.optString("phase", "LOBBY")),
        o.optInt("rounds"), o.optInt("round"), o.optInt("dice", DICE),
        o.optString("you"), o.optString("hostId"),
        o.optString("winnerId").ifEmpty { null }, o.optString("championId").ifEmpty { null },
        o.optBoolean("tie"), ps,
    )
}

// ---- client -> host: intents ----

object Intent {
    fun join(name: String) = JSONObject().put("t", "join").put("name", name).toString()
    fun roll(idx: List<Int>) = JSONObject().put("t", "roll").put("idx", JSONArray(idx)).toString()
    fun done() = JSONObject().put("t", "done").toString()
    fun rounds(n: Int) = JSONObject().put("t", "rounds").put("n", n).toString()
    fun start() = JSONObject().put("t", "start").toString()
    fun next() = JSONObject().put("t", "next").toString()
    fun restart() = JSONObject().put("t", "restart").toString()
}
