package com.znikang.idice

import com.znikang.idice.game.BigTwo
import com.znikang.idice.game.Combo
import com.znikang.idice.game.Game
import com.znikang.idice.game.Kind
import com.znikang.idice.game.Mode
import com.znikang.idice.game.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BigTwoTest {
    // card helper: rank text + suit letter, e.g. c("3C"), c("2S"), c("10H")
    private fun c(s: String): Int {
        val ranks = listOf("3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A", "2")
        val suit = "CDHS".indexOf(s.last())
        return ranks.indexOf(s.dropLast(1)) * 4 + suit
    }
    private fun k(vararg s: String): Combo? = BigTwo.classify(s.map { c(it) })

    @Test fun order() {
        assertTrue(c("2C") > c("AS"))          // 2 is the biggest rank
        assertTrue(c("3S") > c("3H"))          // ♠ > ♥ > ♦ > ♣
        assertTrue(c("3H") > c("3D") && c("3D") > c("3C"))
        assertEquals(0, c("3C"))
    }

    @Test fun kinds() {
        assertEquals(Kind.SINGLE, k("7H")!!.kind)
        assertEquals(Kind.PAIR, k("7H", "7C")!!.kind)
        assertNull(k("7H", "8H"))
        assertEquals(Kind.STRAIGHT, k("3C", "4D", "5H", "6S", "7C")!!.kind)
        assertEquals(Kind.STRAIGHT, k("AC", "2D", "3H", "4S", "5C")!!.kind)      // A2345
        assertEquals(Kind.STRAIGHT, k("10C", "JD", "QH", "KS", "AC")!!.kind)     // 10JQKA
        assertNull(k("JC", "QD", "KH", "AS", "2C"))                              // no wrap past A
        assertEquals(Kind.FULL_HOUSE, k("9C", "9D", "9H", "4S", "4C")!!.kind)
        assertEquals(Kind.FOUR, k("9C", "9D", "9H", "9S", "4C")!!.kind)
        assertEquals(Kind.STRAIGHT_FLUSH, k("5H", "6H", "7H", "8H", "9H")!!.kind)
        assertNull(k("5H", "6H", "7H", "8H", "JH"))                              // plain flush isn't a combo
        assertNull(k("5H", "5D", "5C"))                                          // no triples alone
    }

    @Test fun beats() {
        assertTrue(k("2C")!!.beats(k("AS")!!))
        assertTrue(k("8S", "8C")!!.beats(k("8H", "8D")!!))                       // pair with the ♠ wins
        assertFalse(k("8S")!!.beats(k("8S", "8C")!!))                            // different sizes never compete
        assertTrue(k("3C", "3D", "3H", "4S", "4C")!!.beats(k("10C", "JD", "QH", "KS", "AC")!!)) // 葫蘆 > 順子
        assertTrue(k("3C", "3D", "3H", "3S", "4C")!!.beats(k("2C", "2D", "2H", "AS", "AC")!!))  // 鐵支 > 葫蘆
        assertTrue(k("3C", "4C", "5C", "6C", "7C")!!.beats(k("2C", "2D", "2H", "2S", "AC")!!))  // 同花順 > 鐵支
        assertTrue(k("4C", "5D", "6H", "7S", "8C")!!.beats(k("3C", "4D", "5H", "6S", "7S")!!))  // higher run
        assertTrue(k("3C", "4D", "5H", "6S", "7S")!!.beats(k("3D", "4C", "5D", "6H", "7H")!!))  // same run, top ♠ > ♥
        assertTrue(k("2C", "3D", "4H", "5S", "6C")!!.beats(k("AC", "2D", "3H", "4S", "5S")!!))  // 23456 > A2345
    }

    @Test fun legalPlaysRespectMustAndLast() {
        val hand = listOf("3C", "3D", "4H", "5S", "6C", "7D", "9H", "2S").map { c(it) }
        val opening = BigTwo.legalPlays(hand, null, c("3C"))
        assertTrue(opening.isNotEmpty() && opening.all { c("3C") in it.cards })
        val over = BigTwo.legalPlays(hand, k("9S"), null)
        assertEquals(listOf(listOf(c("2S"))), over.map { it.cards })
    }

    private fun botsOnly(n: Int, seed: Int): Game {
        val g = Game("0000", "host", "房主", Random(seed))
        repeat(n) { g.addBot() }
        g.players.removeAll { it.id == "host" }
        g.players[0].isHost = true
        g.chooseMode(Mode.BIGTWO)
        g.configureRounds(1)
        g.start()
        return g
    }

    @Test fun botsFinishARoundWith2to4Players() {
        for (n in 2..4) for (seed in 1..20) {
            val g = botsOnly(n, seed)
            assertEquals(Phase.PLAYING, g.phase)
            assertTrue(g.players.all { it.hand.size == 13 })
            var guard = 0
            while (g.phase == Phase.PLAYING && guard++ < 2000) assertTrue("stuck n=$n seed=$seed", g.botMove())
            assertEquals("n=$n seed=$seed", Phase.REVEAL, g.phase)
            val w = g.players.first { it.id == g.winnerId }
            assertTrue(w.hand.isEmpty())
            assertEquals(0, g.players.sumOf { it.score })      // zero-sum scoring
        }
    }

    @Test fun cannotStartBigTwoWithFivePlayers() {
        val g = Game("0000", "host", "房主")
        repeat(4) { g.addBot() }
        g.chooseMode(Mode.BIGTWO)
        g.start()
        assertEquals(Phase.LOBBY, g.phase)
    }

    @Test fun openingMustIncludeLowestCard() {
        val g = botsOnly(3, 7)
        val opener = g.player(g.turnId!!)!!
        val must = g.mustInclude!!
        assertTrue(must in opener.hand)
        val other = opener.hand.first { it != must }
        assertFalse(g.play(opener.id, listOf(other)))
        assertTrue(g.play(opener.id, listOf(must)))
        assertTrue(g.pass(g.turnId!!))                     // the next player may pass
    }
}
