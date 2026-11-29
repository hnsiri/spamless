package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeFilterTest {
    // Measured on JDK 21: "(a+)+b" and "(\w+\s?)+$" are fast there (JDK 9+ memoizes group loops), but
    // "a*a*a*a*b" takes > 3 s on 250 a's. The test pattern is chosen for that.
    private val slowPattern = "a*a*a*a*b"
    @Test fun slowPatternDetected() = assertTrue(SafeFilter.isTooSlow(slowPattern))
    @Test fun normalPatternNotSlow() = assertFalse(SafeFilter.isTooSlow("you (have )?won .{0,40}(prize|gift)"))
    @Test fun slowRuleFailsOpenAndIsReported() {
        val bad = Rule(Action.BLOCK, Field.BODY, slowPattern); var slow: Rule? = null
        val v = SafeFilter.check(listOf(Rule(Action.BLOCK, Field.SENDER, "nomatch"), bad), "x", "a".repeat(300) + "!") { slow = it }
        assertEquals(Verdict.ALLOW, v); assertEquals(bad, slow)
    }
    @Test fun slowRuleReportedByOriginalIndex() {
        val bad = Rule(Action.BLOCK, Field.BODY, slowPattern); var slow: Rule? = null
        SafeFilter.check(listOf(Rule(Action.BLOCK, Field.BODY, "(oops"), Rule(Action.BLOCK, Field.SENDER, "nomatch"), bad), "x", "a".repeat(300) + "!") { slow = it }
        assertEquals(bad, slow)
    }
    @Test fun throwingCallbackStillAllows() = assertEquals(Verdict.ALLOW,
        SafeFilter.check(listOf(Rule(Action.BLOCK, Field.BODY, slowPattern)), "x", "a".repeat(300) + "!") { throw IllegalStateException() })
    // A match that crashes (stack overflow in the JDK's recursive engine) is as unusable as a slow one.
    @Test fun crashingPatternCountsAsSlow() = assertTrue(SafeFilter.isTooSlow("(a|1| |b)*x"))
    @Test fun validateForDeviceRejectsSlow() { assertThrows(RuleListException::class.java) {
        SafeFilter.validateForDevice(Rules.toJson(listOf(Rule(Action.BLOCK, Field.BODY, slowPattern)))) } }
}
