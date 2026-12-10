package com.znikang.idice

import com.znikang.idice.game.Cards
import com.znikang.idice.game.Game
import com.znikang.idice.game.Mode
import com.znikang.idice.game.Phase
import com.znikang.idice.net.parseState
import com.znikang.idice.net.toJson
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class OldMaidTest {
    private fun botsOnly(n: Int, seed: Int): Game {
        val g = Game("0000", "host", "房主", Random(seed))
        repeat(n) { g.addBot() }
        g.players.removeAll { it.id == "host" }
        g.players[0].isHost = true
        g.chooseMode(Mode.OLDMAID)
        g.configureRounds(1)
        g.start()
        return g
    }

    private fun noPairs(g: Game) = g.players.all { p ->
        p.hand.filter { it != Cards.JOKER }.groupBy { Cards.rank(it) }.values.all { it.size == 1 }
    }

    @Test fun dealHasNoPairsAndOneJoker() {
        for (n in 2..8) for (seed in 1..10) {
            val g = botsOnly(n, seed)
            assertTrue(noPairs(g))
            assertEquals(1, g.players.sumOf { p -> p.hand.count { it == Cards.JOKER } })
            assertEquals(1, g.players.sumOf { it.hand.size } % 2)   // pairs + the joker
        }
    }

    @Test fun botsFinishARound() {
        for (n in 2..8) for (seed in 1..20) {
            val g = botsOnly(n, seed)
            var guard = 0
            while (g.phase == Phase.PLAYING && guard++ < 5000) {
                assertTrue("stuck n=$n seed=$seed", g.botMove())
                assertTrue(noPairs(g))
            }
            assertEquals("n=$n seed=$seed", Phase.REVEAL, g.phase)
            val loser = g.player(g.loserId!!)!!
            assertEquals(listOf(Cards.JOKER), loser.hand)
            assertEquals(0, loser.delta)
            assertEquals("n=$n seed=$seed places=${g.players.map { it.place }} d=${g.players.map { it.delta }}", g.players.size * (g.players.size - 1) / 2, g.players.sumOf { it.delta })
        }
    }

    @Test fun drawMovesACardAndOnlyTheTwoSeeIt() {
        val g = botsOnly(3, 5)
        val drawer = g.turnId!!
        val target = g.drawTarget!!
        val before = g.player(target)!!.hand.size
        assertFalse(g.draw(target, 0))                       // not your turn
        g.aimAt(drawer, 0)
        assertEquals(0, g.aim)
        assertTrue(g.draw(drawer, 0))
        assertEquals(before - 1, g.player(target)!!.hand.size)
        assertNull(g.aim)
        val third = g.players.first { it.id != drawer && it.id != target }.id
        assertNotNull(parseState(g.toJson(drawer))!!.drawCard)
        assertNotNull(parseState(g.toJson(target))!!.drawCard)
        assertNull(parseState(g.toJson(third))!!.drawCard)
        assertEquals(1, parseState(g.toJson(third))!!.drawSeq)
    }

    @Test fun leavingPassesCardsOn() {
        val g = botsOnly(4, 3)
        val leaver = g.players.first { it.hand.isNotEmpty() }
        val total = g.players.sumOf { it.hand.size }
        g.setConnected(leaver.id, false)
        assertTrue(leaver.hand.isEmpty())
        assertTrue(noPairs(g))
        assertTrue(g.players.sumOf { it.hand.size } <= total)
        var guard = 0
        while (g.phase == Phase.PLAYING && guard++ < 5000) assertTrue(g.botMove())
        assertEquals(Phase.REVEAL, g.phase)
    }
}
