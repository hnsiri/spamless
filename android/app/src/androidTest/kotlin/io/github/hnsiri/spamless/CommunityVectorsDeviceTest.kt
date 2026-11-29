package io.github.hnsiri.spamless

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/** The JVM tests run OpenJDK regex and org.json; these run the same checks on Android's ICU and org.json. */
@RunWith(AndroidJUnit4::class)
class CommunityVectorsDeviceTest {
    private fun asset(name: String) =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).bufferedReader().use { it.readText() }
    // One list per language: <lang>.json with its vectors in <lang>.tests.json, as in the JVM test.
    private val langs by lazy {
        InstrumentationRegistry.getInstrumentation().context.assets.list("")!!.filter { Regex("[a-z]{2}\\.json").matches(it) }.map { it.take(2) }.sorted()
    }
    private fun rules(lang: String) = Rules.parseList(asset("$lang.json"))
    private val allRules by lazy { langs.flatMap { rules(it) } }
    private val candidates = listOf("a*a*a*a*b", "(a+)+b")

    @Test fun languages() = assertTrue(langs.toString(), "en" in langs)

    @Test fun noPatternIsSlow() = allRules.forEach { assertFalse(it.pattern, SafeFilter.isTooSlow(it.pattern)) }

    // Each language's vectors pass with its own list, and with every list at once.
    @Test fun everyVectorPasses() {
        val all = CompiledRules(allRules)
        for (l in langs) {
            val own = CompiledRules(rules(l)); val vectors = JSONArray(asset("$l.tests.json"))
            for (i in 0 until vectors.length()) {
                val v = vectors.getJSONObject(i)
                val expect = Verdict.valueOf(v.getString("expect").uppercase())
                assertEquals("$l $v", expect, evaluate(own, v.getString("sender"), v.getString("body")))
                assertEquals("$l, all lists: $v", expect, evaluate(all, v.getString("sender"), v.getString("body")))
            }
        }
    }

    // Which of the two is slow depends on the engine (JDK memoizes `(a+)+b`); ICU must flag at least one.
    @Test fun slowPatternDetected() {
        assertTrue(candidates.any { SafeFilter.isTooSlow(it) })
        assertFalse(SafeFilter.isTooSlow("you (have )?won .{0,40}(prize|gift)"))
    }

    @Test fun slowRuleFailsOpenAndIsReported() {
        val pattern = candidates.first { SafeFilter.isTooSlow(it) }
        val text = slowText(pattern)
        assertNotNull("no text up to ${Rules.MAX_BODY} chars runs $pattern for 800 ms on this device", text)
        val bad = Rule(Action.BLOCK, Field.BODY, pattern); var slow: Rule? = null
        assertEquals(Verdict.ALLOW, SafeFilter.check(listOf(Rule(Action.BLOCK, Field.SENDER, "nomatch"), bad), "x", text) { slow = it })
        assertEquals(bad, slow)
    }

    // ICU may or may not overflow its stack here; either way the message is allowed.
    @Test fun deepPatternFailsOpen() = assertEquals(Verdict.ALLOW,
        SafeFilter.check(listOf(Rule(Action.BLOCK, Field.BODY, "((((a|b)|c)|d)|e)*x")), "x", "a".repeat(2000)) {})

    // Android's org.json has no depth limit; parseList must turn the StackOverflowError into a rejection.
    @Test fun rejectsDeepNesting() {
        assertThrows(RuleListException::class.java) { Rules.parseList("""{"rules":""" + "[".repeat(100_000)) }
    }

    // The shortest "aaa…!" that keeps one find busy for 800 ms (over the 500 ms budget) on this engine.
    // Lengths grow 10% at a time, so the orphaned match check() leaves behind stays short.
    private fun slowText(pattern: String): String? {
        val p = Pattern.compile(pattern, Rules.FLAGS)
        var n = 8
        while (n <= Rules.MAX_BODY - 1) {
            val text = "a".repeat(n) + "!"
            val start = System.nanoTime()
            p.matcher(text).find()
            if ((System.nanoTime() - start) / 1_000_000 >= 800) return text
            n = maxOf(n + 1, n * 11 / 10)
        }
        return null
    }
}
