package com.znikang.idice.net

import com.znikang.idice.game.DICE
import com.znikang.idice.game.Game
import com.znikang.idice.game.Mode
import com.znikang.idice.game.Phase
import com.znikang.idice.game.Poker
import org.json.JSONArray
import org.json.JSONObject

/** Newline-delimited JSON over TCP, byte-for-byte compatible with the iOS client/host. */

/** Game/protocol version — bump on every rule or protocol change; must match on iOS. */
const val GAME_VERSION = "2.2"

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
    o.put("mode", mode.name.lowercase())
    turnId?.let { o.put("turnId", it) }
    mustInclude?.let { o.put("must", it) }
    lastPlay?.let { lp ->
        o.put("last", JSONObject().put("by", lastBy ?: "").put("cards", JSONArray(lp.cards)).put("kind", lp.kind.label))
    }
    drawTarget?.let { o.put("target", it) }
    aim?.let { o.put("aim", it) }
    loserId?.let { o.put("loserId", it) }
    if (mode == Mode.LIAR) {
        o.put("bids", JSONArray(bids.takeLast(8).map { b ->
            JSONObject().put("by", b.by).put("c", b.count).put("f", b.face).put("z", b.zhai)
        }))
        openBy?.let { o.put("openBy", it); o.put("actual", actual) }
    }
    if (drawSeq > 0) {
        val d = JSONObject().put("seq", drawSeq).put("by", drawBy ?: "").put("from", drawFrom ?: "").put("pair", JSONArray(drawPair))
        // only the two players involved know which card moved
        if (you == drawBy || you == drawFrom) drawCard?.let { d.put("card", it) }
        o.put("draw", d)
    }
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
        // 大老二: everyone sees how many cards each player holds; only you see your own cards
        j.put("count", p.hand.size); j.put("score", p.score); j.put("passed", p.passed); j.put("delta", p.delta)
        j.put("place", p.place); j.put("emote", p.emote); j.put("emoteSeq", p.emoteSeq); j.put("shaking", p.shaking)
        if (p.id == you || phase == Phase.REVEAL || phase == Phase.OVER) j.put("cards", JSONArray(p.hand))
        j.put("stepped", p.steppedThisCall); j.put("usedRegret", p.usedRegret); j.put("needsRoll", p.needsRoll); j.put("inRound", p.inRound)
        if (mode == Mode.DICE && (phase == Phase.REVEAL || phase == Phase.OVER)) {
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
    val count: Int = 0, val cards: List<Int>? = null, val score: Int = 0, val passed: Boolean = false, val delta: Int = 0,
    val place: Int = -1, val emote: String = "", val emoteSeq: Int = 0, val shaking: Boolean = false,
) {
    val takenCount get() = taken.count { it }
}

data class StateView(
    val code: String, val phase: Phase, val rounds: Int, val round: Int, val dice: Int,
    val you: String, val hostId: String, val winnerId: String?, val championId: String?,
    val callerId: String?, val pendingCall: Int?, val remaining: Int,
    val tie: Boolean, val players: List<PlayerView>, val hostVer: String,
    val mode: Mode = Mode.DICE, val turnId: String? = null, val must: Int? = null,
    val lastBy: String? = null, val lastCards: List<Int> = emptyList(), val lastKind: String? = null,
    // 抽鬼牌
    val target: String? = null, val aim: Int? = null, val loserId: String? = null,
    val drawSeq: Int = 0, val drawBy: String? = null, val drawFrom: String? = null,
    val drawCard: Int? = null, val drawPair: List<Int> = emptyList(),
    // 吹牛: bids this 局 (latest last)
    val bids: List<BidView> = emptyList(), val openBy: String? = null, val actual: Int = 0,
) {
    val bid get() = bids.lastOrNull()
    val zhai get() = bid?.zhai == true
    /** Same rule as the host's Game.bidOk, so the picker only offers legal bids. */
    fun bidOk(c: Int, f: Int, z0: Boolean): Boolean {
        if (f !in 1..6) return false
        val z = z0 || f == 1
        val n = players.count { it.connected && it.inRound }
        if (c > n * dice) return false
        val cur = bid ?: return c >= n + if (z) 0 else 1
        if (cur.zhai && !z) return false
        if (z && !cur.zhai) return c >= cur.count
        val r = { x: Int -> if (x == 1) 7 else x }
        return c > cur.count || (c == cur.count && r(f) > r(cur.face))
    }
    val amTarget get() = you == target
    val amTurn get() = you == turnId
    fun nameOf(id: String?) = players.firstOrNull { it.id == id }?.name ?: ""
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
                j.optInt("count"), j.optJSONArray("cards")?.let { a -> (0 until a.length()).map { a.getInt(it) } },
                j.optInt("score"), j.optBoolean("passed"), j.optInt("delta"),
                j.optInt("place", -1), j.optString("emote"), j.optInt("emoteSeq"), j.optBoolean("shaking"),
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
        parseMode(o.optString("mode")),
        o.optString("turnId").ifEmpty { null },
        if (o.has("must")) o.optInt("must") else null,
        o.optJSONObject("last")?.optString("by")?.ifEmpty { null },
        o.optJSONObject("last")?.optJSONArray("cards")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList(),
        o.optJSONObject("last")?.optString("kind")?.ifEmpty { null },
        o.optString("target").ifEmpty { null },
        if (o.has("aim")) o.optInt("aim") else null,
        o.optString("loserId").ifEmpty { null },
        o.optJSONObject("draw")?.optInt("seq") ?: 0,
        o.optJSONObject("draw")?.optString("by")?.ifEmpty { null },
        o.optJSONObject("draw")?.optString("from")?.ifEmpty { null },
        o.optJSONObject("draw")?.let { d -> if (d.has("card")) d.optInt("card") else null },
        o.optJSONObject("draw")?.optJSONArray("pair")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList(),
        o.optJSONArray("bids")?.let { a -> (0 until a.length()).map { i -> a.getJSONObject(i).let { b ->
            BidView(b.optString("by"), b.optInt("c"), b.optInt("f"), b.optBoolean("z")) } } } ?: emptyList(),
        o.optString("openBy").ifEmpty { null },
        o.optInt("actual"),
    )
}

data class BidView(val by: String, val count: Int, val face: Int, val zhai: Boolean) {
    val label get() = "$count 個 ${if (face == 1) "1" else face.toString()}" + if (zhai) " 齋" else ""
}


fun parseMode(s: String) = Mode.values().firstOrNull { it.name.lowercase() == s } ?: Mode.DICE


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
    fun mode(m: Mode) = JSONObject().put("t", "mode").put("m", m.name.lowercase()).toString()
    fun play(cards: List<Int>) = JSONObject().put("t", "play").put("cards", JSONArray(cards)).toString()
    fun pass() = JSONObject().put("t", "pass").toString()
    fun draw(i: Int) = JSONObject().put("t", "draw").put("i", i).toString()
    fun aim(i: Int) = JSONObject().put("t", "aim").put("i", i).toString()
    fun shuffle() = JSONObject().put("t", "shuffle").toString()
    fun emote(e: String) = JSONObject().put("t", "emote").put("e", e).toString()
    fun bid(c: Int, f: Int, z: Boolean) = JSONObject().put("t", "bid").put("c", c).put("f", f).put("z", z).toString()
    fun open() = JSONObject().put("t", "open").toString()
    fun shaking(on: Boolean) = JSONObject().put("t", "shaking").put("on", on).toString()
}
