package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecideTest {
    private val allowCode = Rule(Action.ALLOW, Field.BODY, "code")
    private val blockClub = Rule(Action.BLOCK, Field.SENDER, "^MCI Club$")
    private fun pick(sender: String?, body: String?) = decide(CompiledRules(listOf(blockClub, allowCode)), sender, body)
    private fun blocks(pattern: String, body: String) =
        evaluate(CompiledRules(listOf(Rule(Action.BLOCK, Field.BODY, pattern))), null, body) == Verdict.BLOCK

    @Test fun namesTheAllowRuleFirst() = assertEquals(allowCode, pick("MCI Club", "Your code is 1234"))
    @Test fun namesTheBlockRule() = assertEquals(blockClub, pick("mci club", "New offers this week"))
    @Test fun noMatchIsNull() = assertNull(pick("HAMRAH AVAL", "Hello"))
    @Test fun safeDecideNamesTheRule() =
        assertEquals(blockClub, SafeFilter.decide(listOf(blockClub, allowCode), "MCI Club", "New offers") {})

    @Test fun wholeWordIsAValidFastRule() {
        val p = wholeWord("تور")
        assertNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, p)))
        assertFalse(SafeFilter.isTooSlow(p))
    }
    @Test fun wholeWordMatchesTheWordAlone() {
        assertTrue(blocks(wholeWord("تور"), "تور کیش ویژه"))
        assertTrue(blocks(wholeWord("تور"), "رزرو تور"))
        assertTrue(blocks(wholeWord("تور"), "تور‌های نوروزی")) // ZWNJ is not a letter
        assertTrue(blocks(wholeWord("tour"), "Book a TOUR today"))
    }
    @Test fun wholeWordSkipsLongerWords() {
        assertFalse(blocks(wholeWord("تور"), "فاکتور شما صادر شد"))
        assertFalse(blocks(wholeWord("تور"), "سرویس موتور"))
        assertFalse(blocks(wholeWord("tour"), "Take a detour"))
    }
    @Test fun wholeWordGroupsAlternatives() {
        assertTrue(blocks(wholeWord("win|prize"), "you win"))
        assertFalse(blocks(wholeWord("win|prize"), "the winner is"))
    }
}
