package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class MatchTest {
    private fun finds(pattern: String, text: String) = Pattern.compile(pattern, Rules.FLAGS).matcher(text).find()

    @Test fun containsEscapesEverySpecial() {
        for (c in "\\.^$|?*+()[]{}") {
            val text = "a" + c + "b"
            val p = buildPattern(text, Match.CONTAINS)
            assertTrue(text, finds(p, text))
            assertEquals(text, Match.CONTAINS to text, describe(p))
        }
        assertFalse(finds(buildPattern("a+", Match.CONTAINS), "aa"))
        assertFalse(finds(buildPattern("[x]", Match.CONTAINS), "x"))
        val p = buildPattern("a\\d", Match.CONTAINS)
        assertTrue(finds(p, "a\\d"))
        assertFalse(finds(p, "a1"))
        assertEquals(Match.CONTAINS to "a\\d", describe(p))
    }

    @Test fun wholeWordEscapesAndSkipsLongerWords() {
        val p = buildPattern("a.b", Match.WHOLE_WORD)
        assertTrue(finds(p, "see a.b now"))
        assertFalse(finds(p, "axb"))
        assertFalse(finds(p, "xa.b"))
        assertFalse(finds(buildPattern("تور", Match.WHOLE_WORD), "فاکتور"))
    }

    @Test fun patternIsUnchanged() = assertEquals("\\d{4}", buildPattern("\\d{4}", Match.PATTERN))

    @Test fun describeRoundTrips() {
        for (m in listOf(Match.CONTAINS, Match.WHOLE_WORD))
            for (t in listOf("win", "a.b (1+1)?", "50% off", "تور"))
                assertEquals(m to t, describe(buildPattern(t, m)))
    }

    @Test fun describeHandTypedPatterns() {
        assertEquals(Match.CONTAINS to "a.b", describe("a\\.b"))
        // \bwin\b and \d: a backslash before a letter is regex, not an escaped character (Task 9 review).
        for (p in listOf("a.b", "\\d{4}", "a\\", "\\bwin\\b", "\\d", WHOLE_WORD_START + "a.b" + WHOLE_WORD_END))
            assertEquals(Match.PATTERN to p, describe(p))
    }

    @Test fun ruleFromInputValidatesTheRightText() {
        val (rule, error) = ruleFromInput("+1 800", Match.CONTAINS, Action.BLOCK, Field.SENDER)
        assertNull(error)
        assertEquals(Rule(Action.BLOCK, Field.SENDER, "\\+1 800"), rule)
        assertNotNull(ruleFromInput("+1 800", Match.PATTERN, Action.BLOCK, Field.BODY).second)
        assertNotNull(ruleFromInput("   ", Match.CONTAINS, Action.BLOCK, Field.BODY).second)
        val (none, tooLong) = ruleFromInput("?".repeat(200), Match.CONTAINS, Action.BLOCK, Field.BODY)
        assertNull(none)
        assertEquals(TEXT_TOO_LONG, tooLong)
    }

    // Task 7 lesson: every new way to build a pattern gets a near-match-all test.
    @Test fun builtPatternsThatMatchNearlyEverythingAreRefused() {
        for ((text, m) in listOf("a" to Match.CONTAINS, "1" to Match.WHOLE_WORD, "x 1" to Match.CONTAINS))
            assertNotNull(text, ruleFromInput(text, m, Action.BLOCK, Field.BODY).second)
    }
}
