package com.znikang.idice

import com.znikang.idice.game.Poker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PokerTest {
    private fun rank(vararg d: Int) = Poker.eval(d).rank
    private fun h(vararg d: Int) = Poker.eval(d)

    @Test fun categories() {
        assertEquals(7, rank(4, 4, 4, 4, 4))            // 五條
        assertEquals(6, rank(2, 2, 2, 2, 5))            // 四條
        assertEquals(5, rank(3, 3, 3, 6, 6))            // 葫蘆
        assertEquals(4, rank(1, 2, 3, 4, 5))            // 順子
        assertEquals(4, rank(2, 3, 4, 5, 6))            // 順子
        assertEquals(3, rank(5, 5, 5, 2, 3))            // 三條
        assertEquals(2, rank(6, 6, 2, 2, 4))            // 兩對
        assertEquals(1, rank(4, 4, 1, 2, 6))            // 一對
        assertEquals(0, rank(1, 2, 3, 4, 6))            // 散牌
    }

    @Test fun tieBreaks() {
        assertTrue("six-pair beats two-pair", h(6, 6, 2, 2, 3) > h(5, 5, 4, 4, 3))
        assertTrue("trip 6 beats trip 5", h(6, 6, 6, 1, 2) > h(5, 5, 5, 1, 2))
        assertTrue("2-6 straight beats 1-5", h(2, 3, 4, 5, 6) > h(1, 2, 3, 4, 5))
        assertTrue("five beats four", h(3, 3, 3, 3, 3) > h(6, 6, 6, 6, 1))
    }
}

class BotTest {
    @Test fun botsFinishAGame() {
        val g = com.znikang.idice.game.Game("0000", "host", "房主")
        g.addBot(); g.addBot()
        g.players.removeAll { it.id == "host" }   // bots only: they must be able to play a whole 局 alone
        g.players[0].isHost = true
        g.configureRounds(3)
        g.start()
        var guard = 0
        while (g.phase == com.znikang.idice.game.Phase.ROLLING && guard++ < 500) {
            if (!g.botMove()) break
        }
        assertEquals(com.znikang.idice.game.Phase.REVEAL, g.phase)
        assertTrue(g.players.all { p -> p.taken.all { it } && p.dice.all { it in 1..6 } })
    }
}
