package io.github.hnsiri.spamless

import io.github.hnsiri.spamless.Action.ALLOW
import io.github.hnsiri.spamless.Action.BLOCK
import io.github.hnsiri.spamless.Field.BODY
import io.github.hnsiri.spamless.Field.SENDER
import org.junit.Assert.assertEquals
import org.junit.Test

class MatcherTest {
    private fun r(a: Action, f: Field, p: String) = Rule(a, f, p)
    private fun eval(rules: List<Rule>, s: String?, b: String?) = evaluate(CompiledRules(rules), s, b)

    @Test fun blockMatchesAnywhereCaseInsensitive() = assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, BODY, "free prize")), "+15550001", "Claim your FREE PRIZE now"))
    @Test fun allowBeatsBlock() = assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "prize"), r(ALLOW, BODY, "verification code")), "x", "Your verification code is 1234 prize"))
    @Test fun noMatchIsAllow() = assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "prize")), "x", "hello"))
    @Test fun senderRuleOnlyChecksSender() {
        assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, SENDER, "^prizeco$")), "PRIZECO", "hello"))
        assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, SENDER, "hello")), "PRIZECO", "hello"))
    }
    @Test fun nullBodyStillChecksSender() {
        assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, SENDER, "spammer"), r(BLOCK, BODY, "x")), "Spammer", null))
        assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "x")), "a", null))
        assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "spammer")), "Spammer", null))
    }
    @Test fun bodyRuleOnlyChecksBody() = assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "spammer")), "Spammer", "hello"))
    @Test fun unicodeCaseInsensitive() = assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, BODY, "выиграли")), "x", "ВЫ ВЫИГРАЛИ ПРИЗ"))
    @Test fun bodyTruncatedAt2000() {
        assertEquals(Verdict.ALLOW, eval(listOf(r(BLOCK, BODY, "prize")), "x", "a".repeat(2000) + "prize"))
        assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, BODY, "prize")), "x", "a".repeat(1995) + "prize"))
    }
    @Test fun badRuleIgnored() = assertEquals(Verdict.BLOCK, eval(listOf(r(BLOCK, BODY, "(oops"), r(BLOCK, BODY, "prize")), "x", "prize"))
}
