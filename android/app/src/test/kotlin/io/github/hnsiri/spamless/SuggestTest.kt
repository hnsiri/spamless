package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestTest {
    private fun blocks(pattern: String, body: String) =
        evaluate(CompiledRules(listOf(Rule(Action.BLOCK, Field.BODY, pattern))), null, body) == Verdict.BLOCK

    @Test fun escapesAndGeneralizes() =
        assertEquals("Pay \\$\\d+\\.\\d+ now: \\S+", suggestPattern("Pay $4.15 now: https://ezpass-tolls.info/x?id=9"))
    @Test fun matchesSourceAndNewAmountsAndLinks() {
        val p = suggestPattern("You won a $1000 gift card (claim at http://bit.ly/3xYz)")
        assertNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, p)))
        assertTrue(blocks(p, "You won a $1000 gift card (claim at http://bit.ly/3xYz)"))
        assertTrue(blocks(p, "You won a $50 gift card (claim at https://t.co/abc)"))
    }
    @Test fun multiLineAndUnicode() {
        val s = "Ihr Paket   wartet\nZahlen Sie 2,99 € (Gebühr)"
        assertEquals("Ihr Paket\\s+wartet\\s+Zahlen Sie \\d+,\\d+ € \\(Gebühr\\)", suggestPattern(s))
        assertTrue(blocks(suggestPattern(s), s))
    }
    @Test fun capsLengthOnTokenBoundary() {
        val s = "a.b(c) 12 ".repeat(500); val p = suggestPattern(s)
        assertTrue(p.length <= Rules.MAX_PATTERN)
        assertNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, p)))
        assertFalse(SafeFilter.isTooSlow(p))
        assertTrue(blocks(p, s))
    }
    @Test fun blankGivesBlank() = assertEquals("", suggestPattern(" \n "))

    // Beyond the plan: Unicode digits and spaces must still match their own source.
    @Test fun nonAsciiDigitsAndSpacesStillMatchSource() {
        val s = "کد ۱۲۳۴ تخفیف ویژه"
        assertTrue(blocks(suggestPattern(s), s))
    }

    // Task 7 review: a link-only share suggests \S+, which Add must refuse.
    @Test fun linkOnlySuggestionIsRefused() =
        assertNotNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, suggestPattern("http://bit.ly/3xYz"))))
}
