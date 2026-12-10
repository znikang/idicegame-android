package com.znikang.idice.game

import kotlin.random.Random

// 骰子「拿出」玩法 — pure logic, ported 1:1 with the iOS Swift engine so the two interoperate.

const val DICE = 5
const val MAX_PLAYERS = 8
const val MAX_TAKE = 3   // 每次喊拿出最多 3 顆

enum class Phase { LOBBY, ROLLING, PLAYING, REVEAL, OVER }   // ROLLING = 骰子, PLAYING = 大老二

enum class Mode { DICE, BIGTWO, OLDMAID, LIAR }

/** 吹牛: "[count] 個 [face]"; [zhai] = 齋 (1 不當百搭). */
data class Bid(val by: String, val count: Int, val face: Int, val zhai: Boolean)

const val BIGTWO_MAX = 4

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
    // 大老二
    var hand: MutableList<Int> = mutableListOf(),
    var score: Int = 0,
    var passed: Boolean = false,       // passed since the last play in this trick
    var delta: Int = 0,                // score change in the last 局
    // 抽鬼牌
    var place: Int = -1,               // finishing order this 局 (0 = first out), -1 = still holding cards
    var emote: String = "",            // quick reaction (😏 😱 …)
    var emoteSeq: Int = 0,
    var shaking: Boolean = false,      // 吹牛: shaking the dice cup right now (others see it wobble)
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

    var mode = Mode.DICE

    // 大老二 state (valid during PLAYING)
    var turnId: String? = null
    var lastPlay: Combo? = null
    var lastBy: String? = null
    var passes = 0
    var mustInclude: Int? = null      // the opening play must contain this card (♣3, or the lowest dealt)

    // 抽鬼牌 state (valid during PLAYING): turnId draws from [drawTarget]
    var aim: Int? = null              // the card index the drawer is pointing at (shown live to everyone)
    var drawSeq = 0                   // bumps on every draw
    var drawBy: String? = null
    var drawFrom: String? = null
    var drawCard: Int? = null         // only sent to the two players involved
    var drawPair: List<Int> = emptyList()
    var loserId: String? = null
    private var outCount = 0

    // 吹牛 state (valid during PLAYING): turnId bids next or opens
    var bid: Bid? = null
    val bids = mutableListOf<Bid>()  // this 局's bids, oldest first
    val zhai get() = bid?.zhai == true
    var openBy: String? = null
    var actual = 0                    // how many matched when it was opened
    private var liarStarter: String? = null
    private var botHovers = 0         // how many more cards a drawing bot points at before it draws
    private var reacted = ""           // last thing a bot reacted to (so it reacts once)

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
        if (phase == Phase.PLAYING && !on && mode == Mode.OLDMAID) { oldMaidLeave(id); return }
        if (phase == Phase.PLAYING && !on && mode == Mode.LIAR) { liarLeave(id); return }
        if (phase == Phase.PLAYING && !on) {
            val live = order
            when {
                live.size < 2 -> live.firstOrNull()?.let { endBigTwoRound(it) }
                turnId == id -> { turnId = nextAfter(id); if (lastBy == id) lastBy = null }
            }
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

    /** True when a bot may have something to do (the host then schedules [botMove]). */
    val botsActive get() = hasBots && (phase == Phase.ROLLING || phase == Phase.PLAYING)

    /** One computer move, if one is due (bots only look at their own dice / cards). True if state changed. */
    fun botMove(): Boolean {
        if (phase == Phase.PLAYING) return when (mode) { Mode.OLDMAID -> botOldMaid(); Mode.LIAR -> botLiar(); else -> botBigTwo() }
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

    fun chooseMode(m: Mode) { if (phase == Phase.LOBBY) mode = m }

    /** Players count allowed to start the chosen game. */
    fun canStart(): Boolean {
        val n = players.count { it.connected }
        return if (mode == Mode.BIGTWO) n in 2..BIGTWO_MAX else n >= 2
    }

    fun start() {
        if (phase != Phase.LOBBY || !canStart()) return
        round = 1
        beginRound()
    }

    private fun beginRound() {
        if (mode == Mode.BIGTWO) { beginBigTwo(); return }
        if (mode == Mode.OLDMAID) { beginOldMaid(); return }
        if (mode == Mode.LIAR) { beginLiar(); return }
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
        val liar = phase == Phase.PLAYING && mode == Mode.LIAR
        if (!liar && (phase != Phase.ROLLING || pendingCall != null)) return
        val p = player(id) ?: return
        if (!p.needsRoll) return
        for (i in 0 until DICE) if (!p.taken[i]) p.dice[i] = rng.nextInt(1, 7)
        p.needsRoll = false
        p.shaking = false
        p.rolls++
    }

    /** 吹牛: start/stop shaking your cup (before you've rolled) — everyone sees it wobble. */
    fun setShaking(id: String, on: Boolean) {
        if (phase != Phase.PLAYING || mode != Mode.LIAR) return
        val p = player(id) ?: return
        p.shaking = on && p.needsRoll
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
            val pts: (Player) -> Int = { if (mode != Mode.DICE) it.score else it.wins }
            val max = live.maxOfOrNull(pts) ?: 0
            val tops = live.filter { pts(it) == max }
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
        turnId = null; lastPlay = null; lastBy = null; passes = 0; mustInclude = null
        aim = null; drawBy = null; drawFrom = null; drawCard = null; drawPair = emptyList(); loserId = null
        bid = null; bids.clear(); openBy = null; actual = 0; liarStarter = null
        for (p in players) {
            p.place = -1
            p.wins = 0; p.score = 0; p.delta = 0; p.hand = mutableListOf(); p.passed = false
            p.taken = BooleanArray(DICE); p.steppedThisCall = false; p.usedRegret = false; p.needsRoll = false; p.inRound = false
        }
    }

    // ---------------- 大老二 ----------------

    private fun beginBigTwo() {
        phase = Phase.PLAYING
        winnerId = null; tie = false
        lastPlay = null; lastBy = null; passes = 0
        for (p in players) { p.inRound = p.connected; p.hand = mutableListOf(); p.passed = false; p.delta = 0 }
        val live = order
        val deck = (0 until 52).shuffled(rng)
        live.forEachIndexed { i, p -> p.hand = deck.subList(i * 13, i * 13 + 13).sorted().toMutableList() }
        // ♣3 opens; with fewer than 4 players it may be undealt, then the lowest dealt card opens
        val lowest = live.flatMap { it.hand }.minOrNull()
        mustInclude = lowest
        turnId = live.firstOrNull { lowest != null && lowest in it.hand }?.id
    }

    private fun nextAfter(id: String): String? {
        val live = order
        if (live.isEmpty()) return null
        val all = players.filter { it.connected && it.inRound || it.id == id }
        val i = all.indexOfFirst { it.id == id }
        if (i < 0) return live.first().id
        for (k in 1..all.size) {
            val p = all[(i + k) % all.size]
            if (p.connected && p.inRound) return p.id
        }
        return live.first().id
    }

    /** Play [cards] on your turn. Returns false if it isn't a legal play. */
    fun play(id: String, cards: List<Int>): Boolean {
        if (phase != Phase.PLAYING || id != turnId) return false
        val p = player(id) ?: return false
        if (!cards.all { it in p.hand }) return false
        val combo = BigTwo.classify(cards) ?: return false
        mustInclude?.let { if (it !in combo.cards) return false }
        lastPlay?.let { if (!combo.beats(it)) return false }
        p.hand.removeAll(combo.cards)
        lastPlay = combo; lastBy = id; passes = 0; mustInclude = null
        for (q in players) q.passed = false
        if (p.hand.isEmpty()) { endBigTwoRound(p); return true }
        turnId = nextAfter(id)
        return true
    }

    /** Pass on your turn (not allowed when you lead). */
    fun pass(id: String): Boolean {
        if (phase != Phase.PLAYING || id != turnId || lastPlay == null) return false
        val p = player(id) ?: return false
        p.passed = true
        passes++
        val live = order
        if (passes >= live.size - 1) {
            // everyone else passed: the last player to play leads a new trick
            val leader = lastBy?.takeIf { lb -> live.any { it.id == lb } } ?: nextAfter(id)
            lastPlay = null; lastBy = null; passes = 0
            for (q in players) q.passed = false
            turnId = leader
        } else turnId = nextAfter(id)
        return true
    }

    private fun endBigTwoRound(w: Player) {
        phase = Phase.REVEAL
        winnerId = w.id; tie = false; turnId = null
        var sum = 0
        for (l in order) if (l.id != w.id) { val pen = l.hand.size; l.score -= pen; l.delta = -pen; sum += pen }
        w.score += sum; w.delta = sum; w.wins++
    }

    /** 電腦玩家 for 大老二: lead the lowest card in the biggest group; follow with the smallest beater. */
    private fun botBigTwo(): Boolean {
        val b = turnId?.let { player(it) } ?: return false
        if (!b.isBot) return false
        val legal = BigTwo.legalPlays(b.hand, lastPlay, mustInclude)
        val last = lastPlay
        if (last == null) {
            val low = b.hand.minOrNull() ?: return false
            val pick = legal.filter { low in it.cards }
                .sortedWith(compareByDescending<Combo> { it.kind.size }.thenBy { it.kind.tier }.thenBy { it.key })
                .firstOrNull() ?: legal.firstOrNull() ?: return false
            return play(b.id, pick.cards)
        }
        if (legal.isEmpty()) return pass(b.id)
        val pick = legal.first()
        // don't burn a 2 too early while everyone still has plenty of cards
        val othersMin = order.filter { it.id != b.id }.minOfOrNull { it.hand.size } ?: 13
        if (pick.cards.any { Cards.rank(it) == 12 } && othersMin > 5 && rng.nextInt(3) == 0) return pass(b.id)
        return play(b.id, pick.cards)
    }

    // ---------------- 抽鬼牌 ----------------

    /** Quick reaction, any time. */
    fun emote(id: String, e: String) {
        val p = player(id) ?: return
        if (e.isEmpty() || e.length > 8) return
        p.emote = e; p.emoteSeq++
    }

    private val holders get() = order.filter { it.hand.isNotEmpty() }

    /** The next seated player after [id] who still holds cards (not [id] itself). */
    private fun nextHolder(id: String): Player? {
        val all = players.filter { it.connected && it.inRound || it.id == id }
        val i = all.indexOfFirst { it.id == id }
        if (i < 0) return holders.firstOrNull { it.id != id }
        for (k in 1 until all.size) {
            val p = all[(i + k) % all.size]
            if (p.connected && p.inRound && p.hand.isNotEmpty()) return p
        }
        return null
    }

    /** Who the current drawer draws from. */
    val drawTarget: String? get() = if (phase == Phase.PLAYING && mode == Mode.OLDMAID) turnId?.let { nextHolder(it)?.id } else null

    /** Throw away every pair (same rank) from a hand; returns the discarded cards. */
    private fun discardPairs(p: Player): List<Int> {
        val out = mutableListOf<Int>()
        for ((_, cs) in p.hand.filter { it != Cards.JOKER }.groupBy { Cards.rank(it) }) {
            out += cs.take(cs.size / 2 * 2)
        }
        p.hand.removeAll(out)
        return out
    }

    private fun markOut(p: Player) { if (p.place < 0 && p.hand.isEmpty()) p.place = outCount++ }

    private fun beginOldMaid() {
        phase = Phase.PLAYING
        winnerId = null; tie = false; loserId = null
        aim = null; drawBy = null; drawFrom = null; drawCard = null; drawPair = emptyList(); outCount = 0
        for (p in players) { p.inRound = p.connected; p.hand = mutableListOf(); p.place = -1; p.delta = 0 }
        val live = order
        if (live.isEmpty()) return
        val first = (round - 1).coerceAtLeast(0) % live.size
        val deck = ((0 until 52) + Cards.JOKER).shuffled(rng)
        deck.forEachIndexed { i, c -> live[(first + i) % live.size].hand.add(c) }
        for (k in live.indices) { val p = live[(first + k) % live.size]; discardPairs(p); p.hand.shuffle(rng); markOut(p) }
        val start = (0 until live.size).map { live[(first + it) % live.size] }.firstOrNull { it.hand.isNotEmpty() }
        turnId = start?.id
        checkOldMaidEnd()
    }

    /** The drawer points at a card (not drawn yet) — everyone sees it live. */
    fun aimAt(id: String, idx: Int) {
        if (phase != Phase.PLAYING || mode != Mode.OLDMAID || id != turnId) return
        val t = drawTarget?.let { player(it) } ?: return
        aim = idx.takeIf { it in t.hand.indices }
    }

    /** The player being drawn from mixes up their cards. */
    fun shuffleHand(id: String) {
        if (phase != Phase.PLAYING || mode != Mode.OLDMAID) return
        val p = player(id) ?: return
        p.hand.shuffle(rng)
        if (id == drawTarget) aim = null
    }

    /** Draw the card at [idx] from the player after you. */
    fun draw(id: String, idx: Int): Boolean {
        if (phase != Phase.PLAYING || mode != Mode.OLDMAID || id != turnId) return false
        val p = player(id) ?: return false
        val t = drawTarget?.let { player(it) } ?: return false
        if (idx !in t.hand.indices) return false
        val card = t.hand.removeAt(idx)
        p.hand.add(card)
        val mate = p.hand.firstOrNull { it != card && it != Cards.JOKER && card != Cards.JOKER && Cards.rank(it) == Cards.rank(card) }
        drawPair = if (mate != null) { p.hand.remove(mate); p.hand.remove(card); listOf(mate, card) } else emptyList()
        drawBy = id; drawFrom = t.id; drawCard = card; drawSeq++; aim = null
        t.hand.shuffle(rng)
        markOut(t); markOut(p)
        if (checkOldMaidEnd()) return true
        turnId = nextHolder(id)?.id
        return true
    }

    /** One left holding cards (the joker) → round over. */
    private fun checkOldMaidEnd(): Boolean {
        val h = holders
        if (h.size > 1) return false
        endOldMaid(h.firstOrNull())
        return true
    }

    private fun endOldMaid(loser: Player?) {
        phase = Phase.REVEAL
        turnId = null; aim = null; tie = false
        loserId = loser?.id
        val live = order
        val n = live.size
        // 先出完的人分數高:第 1 個出完 n-1 分 … 拿著鬼牌的人 0 分
        for (p in live) {
            p.delta = if (p.id == loserId || p.place < 0) 0 else maxOf(0, n - 1 - p.place)
            p.score += p.delta
        }
        val w = live.filter { it.place >= 0 }.minByOrNull { it.place }
        winnerId = w?.id
        w?.wins = (w?.wins ?: 0) + 1
    }

    /** Someone left mid-round: hand their cards to the next holder so every pair can still be made. */
    private fun oldMaidLeave(id: String) {
        val p = player(id) ?: return
        val heir = nextHolder(id)
        if (p.hand.isNotEmpty() && heir != null) {
            heir.hand.addAll(p.hand); p.hand.clear()
            discardPairs(heir); heir.hand.shuffle(rng); markOut(heir)
        }
        if (checkOldMaidEnd()) return
        if (turnId == id || player(turnId ?: "")?.hand?.isEmpty() != false) turnId = heir?.takeIf { it.hand.isNotEmpty() }?.id ?: holders.firstOrNull()?.id
        aim = null
    }

    /** How long the host waits before the next bot move (抽鬼牌: quick finger moves, a pause after each draw). */
    fun botDelayMs(): Long = when {
        mode == Mode.LIAR && phase == Phase.PLAYING -> if (allRolled) (1100..2000).random(rng).toLong()
            else if (order.any { it.isBot && it.shaking }) (900..1500).random(rng).toLong() else (300..700).random(rng).toLong()
        mode != Mode.OLDMAID || phase != Phase.PLAYING -> (700..1300).random(rng).toLong()
        aim == null -> (1500..2100).random(rng).toLong()      // let the last draw's reveal play out
        else -> (550..950).random(rng).toLong()
    }

    /**
     * 電腦玩家 for 抽鬼牌. A drawing bot hovers over 2–4 cards before it commits, so you can watch its finger;
     * a bot being drawn from reacts to where the finger is (honestly, mostly) and gloats when its joker is taken.
     */
    private fun botOldMaid(): Boolean {
        val tid = turnId ?: return false
        val t = drawTarget?.let { player(it) } ?: return false
        // the bot that just lost/took the joker reacts once
        if (drawSeq > 0 && drawCard == Cards.JOKER && reacted != "d$drawSeq") {
            reacted = "d$drawSeq"
            val from = drawFrom?.let { player(it) }
            val by = drawBy?.let { player(it) }
            if (from != null && from.isBot && rng.nextInt(3) != 0) { emote(from.id, "😈"); return true }
            if (by != null && by.isBot && rng.nextInt(3) != 0) { emote(by.id, "😱"); return true }
        }
        // a bot being drawn from reacts to the finger (60% honest — it might be bluffing)
        val a = aim
        if (t.isBot && a != null && a in t.hand.indices && reacted != "a$drawSeq:$a") {
            reacted = "a$drawSeq:$a"
            if (rng.nextInt(5) < 3) {
                val joker = t.hand[a] == Cards.JOKER
                val honest = rng.nextInt(5) < 3
                val pool = if (joker == honest) listOf("😏", "🤫", "😈") else listOf("😱", "🙏")
                emote(t.id, pool[rng.nextInt(pool.size)])
                return true
            }
        }
        val b = player(tid) ?: return false
        if (!b.isBot) return false
        val n = t.hand.size
        if (a == null) { botHovers = rng.nextInt(1, 4); aim = rng.nextInt(n); return true }
        if (botHovers > 0 && n > 1) {
            botHovers--
            var j = rng.nextInt(n - 1); if (j >= a) j++
            aim = j
            return true
        }
        return draw(b.id, a.coerceIn(0, n - 1))
    }

    // ---------------- 吹牛 ----------------

    /** 1 is the biggest face when comparing bids of the same count. */
    private fun faceRank(f: Int) = if (f == 1) 7 else f

    /** The smallest count allowed for the first bid: 人數+1 (齋: 人數). */
    fun liarMin(z: Boolean) = order.size + if (z) 0 else 1

    /** Is "[c] 個 [f]" (齋 if [z] or f == 1) a legal next bid? */
    fun bidOk(c: Int, f: Int, z0: Boolean): Boolean {
        if (f !in 1..6) return false
        val z = z0 || f == 1
        if (c > order.size * DICE) return false
        val cur = bid ?: return c >= liarMin(z)
        if (cur.zhai && !z) return false                       // once 齋, stays 齋
        if (z && !cur.zhai) return c >= cur.count             // 改喊齋: same count is enough
        return c > cur.count || (c == cur.count && faceRank(f) > faceRank(cur.face))
    }

    /** How many dice on the table count for "x 個 [f]". */
    fun countFace(f: Int, z: Boolean): Int =
        order.sumOf { p -> p.dice.count { d -> d == f || (!z && f != 1 && d == 1) } }

    private fun beginLiar() {
        phase = Phase.PLAYING
        winnerId = null; tie = false; loserId = null
        bid = null; bids.clear(); openBy = null; actual = 0
        for (p in players) {
            p.inRound = p.connected; p.delta = 0
            for (i in 0 until DICE) { p.dice[i] = 0; p.taken[i] = false }
            p.needsRoll = p.connected; p.shaking = false
        }
        val live = order
        if (live.isEmpty()) return
        // 輸的人先喊; round 1 (or if they left) by seat
        turnId = liarStarter?.takeIf { s -> live.any { it.id == s } } ?: live[(round - 1).coerceAtLeast(0) % live.size].id
    }

    /** Bid "[c] 個 [f]" (齋 if [z]) on your turn. */
    fun bidLiar(id: String, c: Int, f: Int, z: Boolean): Boolean {
        if (phase != Phase.PLAYING || mode != Mode.LIAR || id != turnId || !allRolled) return false
        if (!bidOk(c, f, z)) return false
        val b = Bid(id, c, f, z || f == 1)
        bid = b; bids += b
        turnId = nextAfter(id)
        return true
    }

    /** 開! Count the table: the bid stands → the opener loses, otherwise the bidder loses. */
    fun openLiar(id: String): Boolean {
        if (phase != Phase.PLAYING || mode != Mode.LIAR || id != turnId) return false
        val b = bid ?: return false
        openBy = id
        actual = countFace(b.face, b.zhai)
        val loser = if (actual >= b.count) id else b.by
        endLiar(loser, if (loser == id) b.by else id)
        return true
    }

    private fun endLiar(loser: String?, winner: String?) {
        phase = Phase.REVEAL
        turnId = null; tie = false
        loserId = loser; winnerId = winner
        liarStarter = loser
        for (p in order) p.delta = 0
        player(loser ?: "")?.let { it.delta = -1; it.score -= 1 }
        player(winner ?: "")?.let { it.wins += 1 }
    }

    private fun liarLeave(id: String) {
        val live = order
        if (live.size < 2) { endLiar(null, live.firstOrNull()?.id); return }
        if (turnId == id) turnId = nextAfter(id)
    }

    /** P(at least [need] successes in [n] tries with chance [p]). */
    private fun atLeast(need: Int, n: Int, p: Double): Double {
        if (need <= 0) return 1.0
        if (need > n) return 0.0
        var sum = 0.0
        var c = 1.0                                   // C(n, k), built up
        for (k in 0..n) {
            if (k > 0) c = c * (n - k + 1) / k
            if (k >= need) sum += c * Math.pow(p, k.toDouble()) * Math.pow(1 - p, (n - k).toDouble())
        }
        return sum
    }

    /** How likely a bid is true from a bot's point of view (its own dice known, the rest random). */
    private fun chance(me: Player, c: Int, f: Int, z: Boolean): Double {
        val own = me.dice.count { d -> d == f || (!z && f != 1 && d == 1) }
        val unknown = (order.size - 1) * DICE
        val p = if (z || f == 1) 1.0 / 6 else 1.0 / 3
        return atLeast(c - own, unknown, p)
    }

    /**
     * 電腦玩家 for 吹牛: rolls, then either opens a bid that's probably false, or raises to the most
     * believable bid (mostly faces it holds, sometimes a bluff).
     */
    private fun botLiar(): Boolean {
        // bots shake their cup for a moment, then slam it down
        order.firstOrNull { it.isBot && it.needsRoll && it.shaking }?.let { roll(it.id); return true }
        order.firstOrNull { it.isBot && it.needsRoll }?.let { it.shaking = true; return true }
        if (!allRolled) return false
        val b = turnId?.let { player(it) } ?: return false
        if (!b.isBot) return false
        val cur = bid
        if (cur != null) {
            val p = chance(b, cur.count, cur.face, cur.zhai)
            if (p < 0.3 + rng.nextDouble() * 0.15) return openLiar(b.id)
        }
        // candidate raises: a few counts above the current one, every face, 齋 or not
        val base = cur?.count ?: liarMin(true)
        var best: Bid? = null
        var bestScore = -1e9
        for (c in base..base + 2) for (f in 1..6) for (z in listOf(false, true)) {
            if (!bidOk(c, f, z)) continue
            val zz = z || f == 1
            val score = chance(b, c, f, zz) - (c - base) * 0.08 + rng.nextDouble() * 0.25
            if (score > bestScore) { bestScore = score; best = Bid(b.id, c, f, zz) }
        }
        val pick = best ?: return if (cur != null) openLiar(b.id) else false
        return bidLiar(b.id, pick.count, pick.face, pick.zhai)
    }
}
