package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Matcher

class SafeFilterTest {
    // Measured on JDK 21: "(a+)+b" and "(\w+\s?)+$" are fast there (JDK 9+ memoizes group loops), but
    // "a*a*a*a*b" takes > 3 s on 250 a's. The test pattern is chosen for that.
    private val slowPattern = "a*a*a*a*b"
    // About 2 s on JDK 21 (0.5 s at 100, 4 s at 150): over the budget, and the orphaned match ends soon
    // instead of burning a core while later timing tests run.
    private val slowText = "a".repeat(140) + "!"
    // Overflows the JDK's stack on 2000 a's every time, even after JIT warm-up (20000/20000 runs).
    // "(a|1| |b)*x" stops overflowing once warm, so it made these tests depend on their order.
    private val crashPattern = "((((a|b)|c)|d)|e)*x"
    @Test fun slowPatternDetected() = assertTrue(SafeFilter.isTooSlow(slowPattern))
    @Test fun normalPatternNotSlow() = assertFalse(SafeFilter.isTooSlow("you (have )?won .{0,40}(prize|gift)"))
    // A stall (GC, a busy phone) isn't slowness: a timed-out stress string gets one retry.
    private fun stallingFirst(stalls: Int): (Matcher) -> Boolean {
        val calls = AtomicInteger()
        return { if (calls.getAndIncrement() < stalls) Thread.sleep(SafeFilter.STRESS_MS * 2); it.find() }
    }
    @Test fun oneStallIsRetried() = assertFalse(SafeFilter.isTooSlow("abc", stallingFirst(1)))
    @Test fun stallOnTheRetryCountsAsSlow() = assertTrue(SafeFilter.isTooSlow("abc", stallingFirst(2)))
    @Test fun slowRuleFailsOpenAndIsReported() {
        val bad = Rule(Action.BLOCK, Field.BODY, slowPattern); var slow: Rule? = null
        val v = SafeFilter.check(listOf(Rule(Action.BLOCK, Field.SENDER, "nomatch"), bad), "x", slowText) { slow = it }
        assertEquals(Verdict.ALLOW, v); assertEquals(bad, slow)
    }
    @Test fun slowRuleReportedByOriginalIndex() {
        val bad = Rule(Action.BLOCK, Field.BODY, slowPattern); var slow: Rule? = null
        SafeFilter.check(listOf(Rule(Action.BLOCK, Field.BODY, "(oops"), Rule(Action.BLOCK, Field.SENDER, "nomatch"), bad), "x", slowText) { slow = it }
        assertEquals(bad, slow)
    }
    @Test fun throwingCallbackStillAllows() = assertEquals(Verdict.ALLOW,
        SafeFilter.check(listOf(Rule(Action.BLOCK, Field.BODY, slowPattern)), "x", slowText) { throw IllegalStateException() })
    // 40 rules of ~25 ms each overrun the budget together; none is slow alone, so none may be disabled
    // (it could be an allow rule, and disabling that would block messages).
    @Test fun overBudgetWithoutOneSlowRuleBlamesNoOne() {
        var slow: Rule? = null
        val v = SafeFilter.check(List(40) { Rule(Action.BLOCK, Field.BODY, "a*a*b") }, "x", "a".repeat(300) + "!") { slow = it }
        assertEquals(Verdict.ALLOW, v); assertNull(slow)
    }
    @Test fun crashingRuleFailsOpenAndIsReported() {
        val bad = Rule(Action.BLOCK, Field.BODY, crashPattern); var slow: Rule? = null
        assertEquals(Verdict.ALLOW, SafeFilter.check(listOf(bad), "x", "a".repeat(2000)) { slow = it })
        assertEquals(bad, slow)
    }
    // Each length at most 1.25x the last, so a pattern that passes one length can't blow up at the next
    // (exponential patterns included) and leave a long orphaned match.
    @Test fun stressLengthsGrowSlowly() {
        val l = SafeFilter.LENGTHS
        assertEquals(8, l.first()); assertEquals(Rules.MAX_BODY, l.last())
        assertTrue(l.zipWithNext().all { (a, b) -> b > a && b <= a * 1.25 })
    }
    // A match that crashes (stack overflow in the JDK's recursive engine) is as unusable as a slow one.
    @Test fun crashingPatternCountsAsSlow() = assertTrue(SafeFilter.isTooSlow(crashPattern))
    @Test fun validateForDeviceRejectsSlow() { assertThrows(RuleListException::class.java) {
        SafeFilter.validateForDevice(Rules.toJson(listOf(Rule(Action.BLOCK, Field.BODY, slowPattern)))) } }
}
