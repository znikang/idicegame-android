package com.znikang.idice.game

import kotlin.random.Random

// 骰子「拿出」玩法 — pure logic, ported 1:1 with the iOS Swift engine so the two interoperate.

const val DICE = 5
const val MAX_PLAYERS = 8
const val MAX_TAKE = 3   // 每次喊拿出最多 3 顆

enum class Phase { LOBBY, ROLLING, REVEAL, OVER }

class Player(
    val id: String,
    var name: String,
    var dice: IntArray = IntArray(DICE),
    var taken: BooleanArray = BooleanArray(DICE),
    var steppedThisCall: Boolean = false,
    var usedRegret: Boolean = false,
    var needsRoll: Boolean = false,
    var inRound: Boolean = false,
    var version: String = "",          // the player's GAME_VERSION (shown in the lobby)
    var rolls: Int = 0,                // bumps on every roll/re-roll (others animate a hidden roll)
    var stepPicks: List<Int> = emptyList(),   // taken this step, hidden from others until the step ends     // playing this 局 (false = joined mid-game, watching)   // must roll (button / shake) before play continues
    var wins: Int = 0,
    var connected: Boolean = true,
    var isHost: Boolean = false,
    var isBot: Boolean = false,        // 電腦玩家 (played by the host)
) {
    val takenCount get() = taken.count { it }
}

/** A scored poker-dice hand. [rank] is the category; [key] breaks ties within a category. */
data class Hand(val rank: Int, val name: String, val key: Long) : Comparable<Hand> {
    override fun compareTo(other: Hand) =
        if (rank != other.rank) rank.compareTo(other.rank) else key.compareTo(other.key)
}

object Poker {
    val NAMES = listOf("散牌", "一對", "兩對", "三條", "順子", "葫蘆", "四條", "五條")

    fun eval(dice: IntArray): Hand {
        val counts = IntArray(7)
        for (d in dice) if (d in 1..6) counts[d]++
        val sizes = (1..6).map { counts[it] }.filter { it > 0 }.sortedDescending()
        val faceSet = dice.filter { it in 1..6 }.toSet()
        val straight = faceSet == setOf(1, 2, 3, 4, 5) || faceSet == setOf(2, 3, 4, 5, 6)
        val rank = when {
            sizes.getOrElse(0) { 0 } == 5 -> 7
            sizes.getOrElse(0) { 0 } == 4 -> 6
            sizes.getOrElse(0) { 0 } == 3 && sizes.getOrElse(1) { 0 } == 2 -> 5
            straight -> 4
            sizes.getOrElse(0) { 0 } == 3 -> 3
            sizes.getOrElse(0) { 0 } == 2 && sizes.getOrElse(1) { 0 } == 2 -> 2
            sizes.getOrElse(0) { 0 } == 2 -> 1
            else -> 0
        }
        val order = (1..6).sortedWith(compareByDescending<Int> { counts[it] }.thenByDescending { it })
        var key = 0L
        for (f in order) repeat(counts[f]) { key = key * 7 + f }
        return Hand(rank, NAMES[rank], key)
    }
}

/**
 * The whole game, owned by the host. Clients send intents (call/regret/take/…); the host mutates
 * here and broadcasts state. Pure logic — unit-tested and mirrored by the iOS host.
 */
class Game(val code: String, hostId: String, hostName: String, val rng: Random = Random.Default) {
    var phase = Phase.LOBBY
    var rounds = 3
    var round = 0
    val players = mutableListOf(Player(hostId, hostName, isHost = true))
    var winnerId: String? = null
    var championId: String? = null
    var tie = false

    // take-out state (valid during ROLLING)
    var remaining = DICE
    var callerIndex = 0
    var pendingCall: Int? = null

    fun player(id: String) = players.firstOrNull { it.id == id }
    val hostId get() = players.first { it.isHost }.id
    private val order get() = players.filter { it.connected && (phase == Phase.LOBBY || it.inRound) }
    val allRolled get() = order.all { !it.needsRoll }
    val callerId: String? get() = order.let { if (it.isEmpty()) null else it[callerIndex % it.size].id }

    fun join(id: String, name: String): Player {
        player(id)?.let { it.name = name; it.connected = true; return it }
        val p = Player(id, name)
        players.add(p)
        return p
    }

    fun setConnected(id: String, on: Boolean) {
        player(id)?.connected = on
        if (phase == Phase.ROLLING) {
            if (pendingCall == null) normalizeCaller() else checkStepDone()
        }
    }

    // ---- 電腦玩家 ----
    val hasBots get() = players.any { it.isBot && it.connected }

    /** Host adds a computer player in the lobby. */
    fun addBot(): Player? {
        if (phase != Phase.LOBBY || players.count { it.connected } >= MAX_PLAYERS) return null
        var n = 1
        while (players.any { it.name == "電腦 $n" }) n++
        val p = Player("bot-" + java.util.UUID.randomUUID(), "電腦 $n", isBot = true)
        players.add(p)
        return p
    }

    fun removeBot(id: String) {
        if (phase == Phase.LOBBY) players.removeAll { it.id == id && it.isBot }
    }

    /** One computer move, if one is due (bots only look at their own dice). True if state changed. */
    fun botMove(): Boolean {
        if (phase != Phase.ROLLING) return false
        val live = order
        if (pendingCall == null) live.firstOrNull { it.isBot && it.needsRoll }?.let { roll(it.id); return true }
        val cid = callerId
        if (pendingCall == null && allRolled && cid != null) {
            val b = player(cid)
            if (b != null && b.isBot) {
                val best = bestGroup(b)
                if (!b.usedRegret && best == 1 && b.takenCount <= 2 && rng.nextBoolean()) { regret(b.id); return true }
                call(b.id, maxOf(1, minOf(MAX_TAKE, remaining, best)))
                return true
            }
        }
        val k = pendingCall
        if (k != null) live.firstOrNull { it.isBot && !it.steppedThisCall }?.let { take(it.id, botPicks(it).take(k)); return true }
        return false
    }

    private fun counts(p: Player) = IntArray(7).also { c -> for (d in p.dice) if (d in 1..6) c[d]++ }

    private fun bestGroup(p: Player): Int {
        val c = counts(p)
        return (0 until DICE).filter { !p.taken[it] && p.dice[it] in 1..6 }.maxOfOrNull { c[p.dice[it]] } ?: 1
    }

    /** Un-taken dice, best first: faces that pair up with more dice, then higher faces. */
    private fun botPicks(p: Player): List<Int> {
        val c = counts(p)
        return (0 until DICE).filter { !p.taken[it] }
            .sortedWith(compareByDescending<Int> { c[p.dice[it]] }.thenByDescending { p.dice[it] })
    }

    /** Host actions */
    fun configureRounds(n: Int) { if (phase == Phase.LOBBY) rounds = n.coerceIn(1, 20) }

    fun start() {
        if (phase != Phase.LOBBY || players.count { it.connected } < 2) return
        round = 1
        beginRound()
    }

    private fun beginRound() {
        phase = Phase.ROLLING
        winnerId = null; tie = false
        remaining = DICE; callerIndex = 0; pendingCall = null
        for (p in players) {
            p.dice = IntArray(DICE)          // 0 = not rolled yet; each player rolls their own
            p.taken = BooleanArray(DICE)
            p.steppedThisCall = false
            p.stepPicks = emptyList()
            p.usedRegret = false
            p.needsRoll = true
            p.inRound = p.connected
        }
        // 每局換人先喊: round 1 starts with the first player, round 2 with the next, …
        callerIndex = (round - 1).coerceAtLeast(0) % maxOf(1, order.size)
    }

    /** A player rolls their own un-taken dice (button or shake). Nothing is rolled automatically. */
    fun roll(id: String) {
        if (phase != Phase.ROLLING || pendingCall != null) return
        val p = player(id) ?: return
        if (!p.needsRoll) return
        for (i in 0 until DICE) if (!p.taken[i]) p.dice[i] = rng.nextInt(1, 7)
        p.needsRoll = false
        p.rolls++
    }

    /** The current caller re-rolls their own un-taken dice (once per 局), before calling. */
    fun regret(id: String) {
        if (phase != Phase.ROLLING || pendingCall != null || id != callerId || !allRolled) return
        val p = player(id) ?: return
        if (p.usedRegret) return
        for (i in 0 until DICE) if (!p.taken[i]) p.dice[i] = rng.nextInt(1, 7)
        p.usedRegret = true
        p.rolls++
    }

    /** The current caller declares how many dice everyone takes out this step. */
    fun call(id: String, k: Int) {
        if (phase != Phase.ROLLING || pendingCall != null || id != callerId || !allRolled) return
        if (k < 1 || k > minOf(MAX_TAKE, remaining)) return
        pendingCall = k
        for (p in players) { p.steppedThisCall = false; p.stepPicks = emptyList() }
    }

    /** A player commits exactly [pendingCall] of their un-taken dice. */
    fun take(id: String, idx: List<Int>) {
        if (phase != Phase.ROLLING) return
        val k = pendingCall ?: return
        val p = player(id) ?: return
        if (!p.connected || p.steppedThisCall) return
        val picks = idx.distinct().filter { it in 0 until DICE && !p.taken[it] }
        if (picks.size != k) return
        for (i in picks) p.taken[i] = true
        p.steppedThisCall = true
        p.stepPicks = picks
        checkStepDone()
    }

    private fun checkStepDone() {
        val k = pendingCall ?: return
        val live = order
        if (live.isEmpty() || !live.all { it.steppedThisCall }) return
        remaining -= k
        pendingCall = null
        for (p in players) p.stepPicks = emptyList()   // this step's picks are revealed now
        if (remaining <= 0) { reveal(); return }
        // un-taken dice go blank; everyone rolls their own again before the next call
        for (p in players) { for (i in 0 until DICE) if (!p.taken[i]) p.dice[i] = 0; p.needsRoll = true }
        callerIndex = (callerIndex + 1) % maxOf(1, live.size)
        for (p in players) p.steppedThisCall = false
    }

    private fun normalizeCaller() {
        val live = order
        if (live.isNotEmpty()) callerIndex %= live.size
    }

    private fun reveal() {
        phase = Phase.REVEAL
        val live = order
        val best = live.maxByOrNull { Poker.eval(it.dice) } ?: return
        val bh = Poker.eval(best.dice)
        val top = live.filter { Poker.eval(it.dice).compareTo(bh) == 0 }
        if (top.size == 1) { winnerId = top[0].id; top[0].wins++; tie = false }
        else { winnerId = null; tie = true }
    }

    fun next() {
        if (phase != Phase.REVEAL) return
        if (round >= rounds) {
            phase = Phase.OVER
            val live = order
            val max = live.maxOfOrNull { it.wins } ?: 0
            val tops = live.filter { it.wins == max }
            championId = if (tops.size == 1) tops[0].id else null
        } else {
            round++
            beginRound()
        }
    }

    fun restart() {
        phase = Phase.LOBBY
        round = 0; winnerId = null; championId = null; tie = false
        remaining = DICE; callerIndex = 0; pendingCall = null
        for (p in players) {
            p.wins = 0; p.taken = BooleanArray(DICE); p.steppedThisCall = false; p.usedRegret = false; p.needsRoll = false; p.inRound = false
        }
    }
}
