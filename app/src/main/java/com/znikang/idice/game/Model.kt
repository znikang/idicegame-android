package com.znikang.idice.game

import kotlin.random.Random

/** Poker dice: 5 dice, up to 3 rolls a turn, re-roll at most 3 dice each time, best hand wins. */

const val DICE = 5
const val MAX_REROLL = 3   // 每輪最多重擲 3 顆（至少留 2 顆）
const val MAX_ROLLS = 3    // 一開始擲一次，之後最多再重擲 2 次

enum class Phase { LOBBY, ROLLING, REVEAL, OVER }

class Player(
    val id: String,
    var name: String,
    var dice: IntArray = IntArray(DICE),
    var rollsLeft: Int = MAX_ROLLS - 1,
    var locked: Boolean = false,
    var hasRolled: Boolean = false,
    var wins: Int = 0,
    var connected: Boolean = true,
    var isHost: Boolean = false,
)

/** A scored poker-dice hand. [rank] is the category; [key] breaks ties within a category. */
data class Hand(val rank: Int, val name: String, val key: Long) : Comparable<Hand> {
    override fun compareTo(other: Hand) =
        if (rank != other.rank) rank.compareTo(other.rank) else key.compareTo(other.key)
}

object Poker {
    // 0..7, index = rank
    val NAMES = listOf("散牌", "一對", "兩對", "三條", "順子", "葫蘆", "四條", "五條")
    val NAMES_EN = listOf("High", "Pair", "Two pair", "Three", "Straight", "Full house", "Four", "Five")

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
        // tie-break key: faces ordered by (count desc, face desc), so a 6-6-6 beats 5-5-5,
        // and a 2-6 straight beats 1-5.
        val order = (1..6).sortedWith(compareByDescending<Int> { counts[it] }.thenByDescending { it })
        var key = 0L
        for (f in order) repeat(counts[f]) { key = key * 7 + f }
        return Hand(rank, NAMES[rank], key)
    }
}

/**
 * The whole game, owned by the host. Clients send intents (join/roll/done/…); the host
 * mutates here and broadcasts the state. Pure logic — no networking — so it is unit-tested
 * and the iOS host mirrors it.
 */
class Game(val code: String, hostId: String, hostName: String, val rng: Random = Random.Default) {
    var phase = Phase.LOBBY
    var rounds = 3
    var round = 0
    val players = mutableListOf(Player(hostId, hostName, isHost = true))
    var winnerId: String? = null     // the round's winner (null = draw)
    var championId: String? = null   // the match winner (null = draw)
    var tie = false

    fun player(id: String) = players.firstOrNull { it.id == id }
    val hostId get() = players.first { it.isHost }.id

    fun join(id: String, name: String): Player {
        player(id)?.let { it.name = name; it.connected = true; return it }
        val p = Player(id, name)
        players.add(p)
        return p
    }

    fun setConnected(id: String, on: Boolean) {
        player(id)?.connected = on
        if (phase == Phase.ROLLING) checkAllDone()
    }

    /** Host actions */
    fun configureRounds(n: Int) { if (phase == Phase.LOBBY) rounds = n.coerceIn(1, 20) }

    fun start() {
        if (phase != Phase.LOBBY || players.count { it.connected } < 1) return
        round = 1
        beginRound()
    }

    private fun beginRound() {
        phase = Phase.ROLLING
        winnerId = null; tie = false
        for (p in players) {
            p.dice = IntArray(DICE) { rng.nextInt(1, 7) }
            p.rollsLeft = MAX_ROLLS - 1
            p.locked = !p.connected   // a disconnected player sits the round out, already "done"
            p.hasRolled = true
        }
        checkAllDone()
    }

    /** A player re-rolls the dice at [rerollIdx] (at most MAX_REROLL of them). */
    fun roll(id: String, rerollIdx: List<Int>) {
        if (phase != Phase.ROLLING) return
        val p = player(id) ?: return
        if (p.locked || p.rollsLeft <= 0) return
        val idx = rerollIdx.distinct().filter { it in 0 until DICE }
        if (idx.isEmpty() || idx.size > MAX_REROLL) return  // must re-roll 1..3
        for (i in idx) p.dice[i] = rng.nextInt(1, 7)
        p.rollsLeft--
        if (p.rollsLeft == 0) p.locked = true
        checkAllDone()
    }

    fun done(id: String) {
        if (phase != Phase.ROLLING) return
        val p = player(id) ?: return
        p.locked = true
        checkAllDone()
    }

    private fun checkAllDone() {
        val live = players.filter { it.connected }
        if (live.isNotEmpty() && live.all { it.locked }) reveal()
    }

    private fun reveal() {
        phase = Phase.REVEAL
        val live = players.filter { it.connected }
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
            val live = players.filter { it.connected }
            val max = live.maxOfOrNull { it.wins } ?: 0
            val tops = live.filter { it.wins == max }
            championId = if (tops.size == 1) tops[0].id else null
        } else {
            round++
            beginRound()
        }
    }

    /** Back to the lobby for another match (same players, scores cleared). */
    fun restart() {
        phase = Phase.LOBBY
        round = 0; winnerId = null; championId = null; tie = false
        for (p in players) { p.wins = 0; p.locked = false; p.hasRolled = false }
    }

    fun handOf(p: Player): Hand? = if (p.hasRolled) Poker.eval(p.dice) else null
}
