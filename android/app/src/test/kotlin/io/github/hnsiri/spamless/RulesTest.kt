package io.github.hnsiri.spamless

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class RulesTest {
    private fun list(vararg r: String) = """{"version":1,"rules":[${r.joinToString(",")}]}"""
    private fun rule(p: String, a: String = "block", f: String = "body") =
        """{"action":"$a","field":"$f","pattern":${JSONObject.quote(p)}}"""

    @Test fun parsesValidList() = assertEquals(
        listOf(Rule(Action.BLOCK, Field.BODY, "won .{0,40}prize"), Rule(Action.ALLOW, Field.SENDER, "^Mom$", "family")),
        Rules.parseList(list(rule("won .{0,40}prize"), """{"action":"allow","field":"sender","pattern":"^Mom$","note":"family"}""")))
    @Test fun roundTrips() { val r = listOf(Rule(Action.BLOCK, Field.BODY, "x\\d+", "n")); assertEquals(r, Rules.parseList(Rules.toJson(r))) }
    @Test fun rejectsHtmlPage() { assertThrows(RuleListException::class.java) { Rules.parseList("<html><body>404</body></html>") } }
    @Test fun rejectsUnknownAction() { assertThrows(RuleListException::class.java) { Rules.parseList(list(rule("x", a = "delete"))) } }
    @Test fun rejectsTooManyRules() { assertThrows(RuleListException::class.java) { Rules.parseList(list(*Array(1001) { rule("w$it") })) } }
    @Test fun rejectsTooBig() { assertThrows(RuleListException::class.java) { Rules.parseList(list(rule("x")) + " ".repeat(262_144)) } }
    @Test fun rejectsLongPattern() { assertThrows(RuleListException::class.java) { Rules.parseList(list(rule("a".repeat(301)))) } }
    @Test fun rejectsBadRegex() { assertThrows(RuleListException::class.java) { Rules.parseList(list(rule("(unclosed"))) } }
    @Test fun rejectsEmptyMatching() = listOf("", "   ", ".*", "a*", "(x)?").forEach {
        assertNotNull(it, Rules.validate(Rule(Action.BLOCK, Field.BODY, it))) }
    // Task 7 review: a shared text that is only a link or number suggests these; they match almost every SMS.
    @Test fun rejectsNearlyEverything() = listOf("\\S+", "\\d+", "\\S+ \\d+", ".", "\\w", "[^!]").forEach {
        assertNotNull(it, Rules.validate(Rule(Action.BLOCK, Field.BODY, it))) }
    // Android's org.json recurses without a depth limit (StackOverflowError); the JVM jar stops at 512.
    @Test fun rejectsDeepNesting() { assertThrows(RuleListException::class.java) { Rules.parseList("""{"rules":""" + "[".repeat(100_000)) } }
    @Test fun rejectsNonStringNote() { assertThrows(RuleListException::class.java) { Rules.parseList(list("""{"action":"block","field":"body","pattern":"x","note":5}""")) } }
    // Task 10's Swift decoder must reject the same rules.
    @Test fun rejectsMalformedRules() = listOf("5", "{}", rule("x", a = "Block"), rule("x", f = "subject"),
        """{"action":"block","field":"body"}""", """{"action":"block","field":"body","pattern":7}""").forEach {
        assertThrows(it, RuleListException::class.java) { Rules.parseList(list(it)) } }
    @Test fun acceptsExactLimits() {
        assertEquals(1000, Rules.parseList(list(*Array(1000) { rule("w$it") })).size)
        assertNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, "a".repeat(300))))
    }
    @Test fun acceptsGoodRule() = assertNull(Rules.validate(Rule(Action.BLOCK, Field.BODY, "prize")))
}
