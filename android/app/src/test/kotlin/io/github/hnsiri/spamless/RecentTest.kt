package io.github.hnsiri.spamless

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentTest {
    @Test fun eachIdIsNewOnce() {
        val recent = Recent(max = 2)
        assertTrue(recent.add("sms:6@100"))
        assertFalse(recent.add("sms:6@100")) // the SMS app re-posted the same message
        assertTrue(recent.add("sms:6@200"))  // a new message in the same conversation
    }

    @Test fun forgetsTheOldest() {
        val recent = Recent(max = 2)
        recent.add("a"); recent.add("b"); recent.add("c")
        assertTrue(recent.add("a"))
        assertFalse(recent.add("c"))
    }
}
