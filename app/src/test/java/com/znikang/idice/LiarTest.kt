package com.znikang.idice

import com.znikang.idice.game.Game
import com.znikang.idice.game.Mode
import com.znikang.idice.game.Phase
import com.znikang.idice.net.parseState
import com.znikang.idice.net.toJson
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class LiarTest {
    private fun botsOnly(n: Int, seed: Int): Game {
        val g = Game("0000", "host", "房主", Random(seed))
        repeat(n) { g.addBot() }
        g.players.removeAll { it.id == "host" }
        g.players[0].isHost = true
        g.chooseMode(Mode.LIAR)
        g.configureRounds(3)
        g.start()
        return g
    }

    private fun rollAll(g: Game) { g.players.forEach { g.roll(it.id) } }

    @Test fun bidRules() {
        val g = botsOnly(3, 1)
        rollAll(g)
        val a = g.turnId!!
        assertFalse(g.bidOk(3, 5, false))      // first bid needs 人數+1 = 4
        assertTrue(g.bidOk(4, 5, false))
        assertTrue(g.bidOk(3, 5, true))        // 齋: 人數 = 3
        assertTrue(g.bidOk(3, 1, false))       // 1 is always 齋
        assertTrue(g.bidLiar(a, 4, 5, false))
        assertFalse(g.bidOk(4, 4, false))      // smaller face
        assertTrue(g.bidOk(4, 6, false))
        assertTrue(g.bidOk(4, 1, false))       // 1 is the biggest face
        assertTrue(g.bidOk(4, 2, true))        // 改喊齋: same count ok
        assertTrue(g.bidOk(5, 2, false))
        val b = g.turnId!!
        assertNotEquals(a, b)
        assertTrue(g.bidLiar(b, 4, 3, true))
        assertTrue(g.zhai)
        assertFalse(g.bidOk(9, 6, false))      // once 齋, stays 齋
        assertTrue(g.bidOk(4, 4, true))
        assertFalse(g.bidOk(16, 4, true))      // more than all dice
    }

    @Test fun openCountsWithWilds() {
        val g = botsOnly(2, 7)
        rollAll(g)
        val (p, q) = g.players
        p.dice = intArrayOf(1, 5, 5, 2, 3); q.dice = intArrayOf(1, 1, 5, 6, 6)
        assertEquals(6, g.countFace(5, false))
        assertEquals(3, g.countFace(5, true))
        assertEquals(3, g.countFace(1, true))
        val a = g.turnId!!; val other = g.players.first { it.id != a }.id
        assertTrue(g.bidLiar(a, 6, 5, false))
        assertTrue(g.openLiar(other))
        assertEquals(Phase.REVEAL, g.phase)
        assertEquals(other, g.loserId)          // 6 個 5 is true → the opener loses
        assertEquals(-1, g.player(other)!!.score)
        val st = parseState(g.toJson(a))!!
        assertEquals(other, st.openBy)
        assertEquals(6, st.actual)
        assertTrue(st.players.all { pl -> pl.dice.all { it in 1..6 } })   // everything shown at reveal
    }

    @Test fun diceStayHiddenWhilePlaying() {
        val g = botsOnly(3, 2)
        rollAll(g)
        val me = g.players[0].id
        val st = parseState(g.toJson(me))!!
        assertTrue(st.players.first { it.id == me }.dice.all { it in 1..6 })
        assertTrue(st.players.filter { it.id != me }.all { p -> p.dice.all { it == -1 } })
    }

    @Test fun botsPlayWholeGames() {
        for (n in 2..7) for (seed in 1..20) {
            val g = botsOnly(n, seed)
            var guard = 0
            while (g.phase != Phase.OVER && guard++ < 5000) {
                if (g.phase == Phase.REVEAL) { g.next(); continue }
                assertTrue("stuck n=$n seed=$seed", g.botMove())
            }
            assertEquals("n=$n seed=$seed", Phase.OVER, g.phase)
            assertEquals(-3, g.players.sumOf { it.score })            // one loser per 局
        }
    }
}
