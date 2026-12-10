package com.znikang.idice.game

/**
 * 大老二 (Big Two), Taiwan rules — pure card logic, mirrored 1:1 by the iOS Swift version.
 *
 * Card id = rank * 4 + suit, so a bigger id is a bigger single card:
 *   rank 0..12 = 3 4 5 6 7 8 9 10 J Q K A 2
 *   suit 0..3  = ♣ ♦ ♥ ♠
 * Combos: 單張, 對子, and five-card 順子 < 葫蘆 < 鐵支 < 同花順. Only same-size combos compete.
 */
object Cards {
    val RANKS = listOf("3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A", "2")
    val SUITS = listOf("♣", "♦", "♥", "♠")
    const val CLUB_3 = 0
    const val JOKER = 52        // 抽鬼牌 only

    fun rank(c: Int) = c / 4
    fun suit(c: Int) = c % 4
    fun name(c: Int) = if (c == JOKER) "鬼牌" else SUITS[suit(c)] + RANKS[rank(c)]
    fun isRed(c: Int) = suit(c) == 1 || suit(c) == 2

    /** Natural position n (A may be 1 or 14, 2 is 2) -> rank index. */
    fun rankOfNatural(n: Int) = when (n) { 1, 14 -> 11; 2 -> 12; else -> n - 3 }
}

enum class Kind(val label: String, val size: Int, val tier: Int) {
    SINGLE("單張", 1, 0), PAIR("對子", 2, 0),
    STRAIGHT("順子", 5, 1), FULL_HOUSE("葫蘆", 5, 2), FOUR("鐵支", 5, 3), STRAIGHT_FLUSH("同花順", 5, 4),
}

data class Combo(val kind: Kind, val key: Int, val cards: List<Int>) {
    /** Same number of cards, and bigger (five-card: higher tier first, then key). */
    fun beats(o: Combo): Boolean {
        if (kind.size != o.kind.size) return false
        if (kind.size == 5 && kind.tier != o.kind.tier) return kind.tier > o.kind.tier
        return key > o.key
    }
}

object BigTwo {
    /** The first natural value s of a 5-card run s..s+4 (1 = A2345 … 10 = 10JQKA), or null. */
    fun straightStart(ranks: List<Int>): Int? {
        val set = ranks.toSet()
        if (set.size != 5) return null
        for (s in 1..10) if ((s until s + 5).map { Cards.rankOfNatural(it) }.toSet() == set) return s
        return null
    }

    fun classify(cards: List<Int>): Combo? {
        val cs = cards.distinct().sorted()
        if (cs.size != cards.size) return null
        return when (cs.size) {
            1 -> Combo(Kind.SINGLE, cs[0], cs)
            2 -> if (Cards.rank(cs[0]) == Cards.rank(cs[1])) Combo(Kind.PAIR, cs[1], cs) else null
            5 -> {
                val ranks = cs.map { Cards.rank(it) }
                val flush = cs.map { Cards.suit(it) }.toSet().size == 1
                val s = straightStart(ranks)
                if (s != null) {
                    val topRank = Cards.rankOfNatural(s + 4)
                    val top = cs.first { Cards.rank(it) == topRank }
                    val key = s * 4 + Cards.suit(top)
                    return Combo(if (flush) Kind.STRAIGHT_FLUSH else Kind.STRAIGHT, key, cs)
                }
                val groups = ranks.groupingBy { it }.eachCount()
                val sizes = groups.values.sortedDescending()
                when (sizes) {
                    listOf(3, 2) -> Combo(Kind.FULL_HOUSE, groups.entries.first { it.value == 3 }.key, cs)
                    listOf(4, 1) -> Combo(Kind.FOUR, groups.entries.first { it.value == 4 }.key, cs)
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun <T> choose(list: List<T>, k: Int): List<List<T>> {
        if (k == 0) return listOf(emptyList())
        if (list.size < k) return emptyList()
        val out = mutableListOf<List<T>>()
        for (i in list.indices) for (rest in choose(list.drop(i + 1), k - 1)) out.add(listOf(list[i]) + rest)
        return out
    }

    /** Every combo that can be made from [hand]. */
    fun allCombos(hand: List<Int>): List<Combo> {
        val out = mutableListOf<Combo>()
        val byRank = hand.groupBy { Cards.rank(it) }
        hand.forEach { out.add(Combo(Kind.SINGLE, it, listOf(it))) }
        byRank.values.forEach { g -> choose(g, 2).forEach { classify(it)?.let(out::add) } }
        // straights / straight flushes: one card from each rank of a run
        for (s in 1..10) {
            val need = (s until s + 5).map { Cards.rankOfNatural(it) }
            if (need.any { byRank[it].isNullOrEmpty() }) continue
            var acc = listOf(emptyList<Int>())
            for (r in need) acc = acc.flatMap { pre -> byRank[r]!!.map { pre + it } }
            acc.forEach { classify(it)?.let(out::add) }
        }
        // full houses and four of a kind
        for ((r, g) in byRank) {
            if (g.size >= 3) for (t in choose(g, 3)) for ((r2, g2) in byRank) if (r2 != r && g2.size >= 2)
                for (p in choose(g2, 2)) classify(t + p)?.let(out::add)
            if (g.size == 4) for (k in hand) if (Cards.rank(k) != r) classify(g + k)?.let(out::add)
        }
        return out.distinctBy { it.cards }
    }

    /** What may be played now: beats [last] (or anything when leading) and contains [must] if set. */
    fun legalPlays(hand: List<Int>, last: Combo?, must: Int?): List<Combo> =
        allCombos(hand).filter { (must == null || must in it.cards) && (last == null || it.beats(last)) }
            .sortedWith(compareBy({ it.kind.size }, { it.kind.tier }, { it.key }))
}
