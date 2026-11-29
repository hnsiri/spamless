package io.github.hnsiri.spamless

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * CI-only static check for community patterns (spec: slow regexes, layer 1). Returns a reason, or null.
 * Rejects lookarounds, backreferences, a repeated group that contains a quantifier or `|`, and more than
 * 3 unbounded quantifiers. ponytail: a scanner, not a parser; `\Q…\E` and nested classes are read as
 * plain characters, so it can only be stricter than needed, never miss a nested group quantifier.
 */
fun lint(pattern: String): String? {
    listOf("(?=", "(?!", "(?<=", "(?<!", "\\k<").firstOrNull { it in pattern }?.let { return "lookaround or backreference: $it" }
    if (Regex("""\\[1-9]""").containsMatchIn(pattern)) return "backreference"

    class Frame(var hasQuant: Boolean = false, var hasAlt: Boolean = false)
    val stack = ArrayDeque(listOf(Frame()))
    var unbounded = 0
    var i = 0

    // Reads a quantifier at i, if any: returns (repeating, unbounded) and moves i past it.
    fun quantifier(): Pair<Boolean, Boolean>? {
        val q = when {
            i >= pattern.length -> return null
            pattern[i] == '*' || pattern[i] == '+' -> { i++; true to true }
            pattern[i] == '?' -> { i++; false to false }
            pattern[i] == '{' -> {
                val m = Regex("""\{(\d+)(,(\d*))?}""").matchAt(pattern, i) ?: return null
                i += m.value.length
                val (comma, max) = m.groupValues[2].isNotEmpty() to m.groupValues[3]
                when {
                    !comma -> false to false                    // {n}
                    max.isEmpty() -> true to true               // {n,}
                    else -> (max.toInt() >= 2) to false         // {n,m}
                }
            }
            else -> return null
        }
        if (i < pattern.length && (pattern[i] == '?' || pattern[i] == '+')) i++   // lazy or possessive
        if (q.second) unbounded++
        return q
    }

    while (i < pattern.length) {
        when (pattern[i]) {
            '(' -> { stack.addLast(Frame()); i++; continue }
            '|' -> { stack.last().hasAlt = true; i++; continue }
            ')' -> {
                val f = stack.removeLast(); i++
                val q = quantifier()
                if (q != null && q.first && (f.hasQuant || f.hasAlt)) return "nested quantifier"
                if (stack.isEmpty()) return "unbalanced parentheses"
                if (f.hasQuant || q != null) stack.last().hasQuant = true
                continue
            }
            '\\' -> i += 2
            '[' -> {
                i++
                while (i < pattern.length && pattern[i] != ']') i += if (pattern[i] == '\\') 2 else 1
                i++
            }
            else -> i++
        }
        if (quantifier() != null) stack.last().hasQuant = true
    }
    return if (unbounded > 3) "more than 3 unbounded quantifiers (use .{0,60}, not .*)" else null
}

class CommunityListTest {
    private val root = File("../..")
    private val rules by lazy { Rules.parseList(File(root, "patterns/community.json").readText()) }
    private val vectors by lazy { JSONArray(File(root, "patterns/tests.json").readText()) }

    @Test fun lintRejectsDangerous() = listOf("(a+)+b", "(a|b)*c", "(\\w+\\s?)+$", "(a)\\1", "(?=x)y", "a*b*c*d*").forEach { assertNotNull(it, lint(it)) }
    @Test fun lintAcceptsSafe() = listOf("you (have )?won .{0,40}(prize|gift)", "(ab|cd){2}", "[(+*]", "\\(a+\\)+", "\\bG-\\d{4,8}\\b").forEach { assertNull(it, lint(it)) }
    @Test fun seedListSize() = assertTrue(rules.size in 20..Rules.MAX_RULES)
    @Test fun everyPatternPassesLint() = rules.forEach { assertNull(it.pattern, lint(it.pattern)) }
    @Test fun noPatternIsSlow() = rules.forEach { assertFalse(it.pattern, SafeFilter.isTooSlow(it.pattern)) }
    @Test fun vectorsCoverBothOutcomes() {
        val expects = (0 until vectors.length()).map { vectors.getJSONObject(it).getString("expect") }
        assertTrue(expects.count { it == "block" } >= 10 && expects.count { it == "allow" } >= 10)
    }
    @Test fun everyVectorPasses() { val c = CompiledRules(rules); for (i in 0 until vectors.length()) { val v = vectors.getJSONObject(i)
        assertEquals(v.toString(), Verdict.valueOf(v.getString("expect").uppercase()), evaluate(c, v.optString("sender", null), v.getString("body"))) } }
}
