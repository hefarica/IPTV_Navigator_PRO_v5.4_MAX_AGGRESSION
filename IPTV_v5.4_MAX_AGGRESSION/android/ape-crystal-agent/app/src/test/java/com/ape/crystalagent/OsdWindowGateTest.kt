package com.ape.crystalagent

import org.junit.Assert.*
import org.junit.Test

class OsdWindowGateTest {
    @Test fun exactlyTenSecondsAndNoRepeatExtension() {
        val g = OsdWindowGate()
        val w = g.open("ott:a", 1000)!!
        assertEquals(11000L, w.deadline)
        assertNull(g.open("ott:a", 9000))
        assertTrue(g.active(w.generation, 10999))
        assertFalse(g.active(w.generation, 11000))
        assertTrue(g.expire(w.generation, 11000))
        assertNull(g.open("ott:a", 12000))
    }
    @Test fun newZapSupersedesOldTimerAndLateReply() {
        val g = OsdWindowGate()
        val a = g.open("ott:a", 0)!!
        val b = g.open("ott:b", 2000)!!
        assertFalse(g.active(a.generation, 3000))
        assertFalse(g.expire(a.generation, 10000))
        assertTrue(g.active(b.generation, 11999))
        assertTrue(g.expire(b.generation, 12000))
    }
    @Test fun leavingClearsEvidence() {
        val g = OsdWindowGate()
        val a = g.open("ott:a", 0)!!
        g.leave()
        assertFalse(g.active(a.generation, 1))
        assertNotNull(g.open("ott:a", 2))
        assertNull(g.open("", 3))
    }
}
