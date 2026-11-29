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
 * 3 unbounded quantifiers. ponytail: a scanner, not a parser. What it can't scan reliably is rejected
 * outright: any `(?` group except `(?:` (lookarounds, flags such as `(?x)`, named groups), `\Q`, a `[`
 * inside a class, and a class that starts with `]` (a literal in Java).
 */
fun lint(pattern: String): String? {
    if ("\\Q" in pattern || "\\k<" in pattern) return "\\Q or a named backreference"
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
                    !comma -> (m.groupValues[1].toInt() >= 3) to false   // {n}: (ab|cd){2} is fine, (a|a){25} isn't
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
    // Java accepts stacked quantifiers such as (a+){1}{2,}; read them all.
    fun quantifiers() = generateSequence { quantifier() }.toList()

    while (i < pattern.length) {
        when (pattern[i]) {
            '(' -> {
                if (pattern.startsWith("(?", i) && !pattern.startsWith("(?:", i)) return "only (?: groups are allowed (no lookarounds or inline flags)"
                stack.addLast(Frame()); i++; continue
            }
            '|' -> { stack.last().hasAlt = true; i++; continue }
            ')' -> {
                val f = stack.removeLast(); i++
                val qs = quantifiers()
                if (qs.any { it.first } && (f.hasQuant || f.hasAlt)) return "nested quantifier"
                if (stack.isEmpty()) return "unbalanced parentheses"
                if (f.hasQuant || qs.isNotEmpty()) stack.last().hasQuant = true
                continue
            }
            '\\' -> i += 2
            '[' -> {
                i++
                if (pattern.startsWith("]", i) || pattern.startsWith("^]", i)) return "a class starting with ]"
                while (i < pattern.length && pattern[i] != ']') {
                    if (pattern[i] == '[') return "a class inside a class"
                    i += if (pattern[i] == '\\') 2 else 1
                }
                i++
            }
            else -> i++
        }
        if (quantifiers().isNotEmpty()) stack.last().hasQuant = true
    }
    if (stack.size != 1) return "unbalanced parentheses"
    return if (unbounded > 3) "more than 3 unbounded quantifiers (use .{0,60}, not .*)" else null
}

class CommunityListTest {
    private val root = File("../..")
    private val rules by lazy { Rules.parseList(File(root, "patterns/community.json").readText()) }
    private val vectors by lazy { JSONArray(File(root, "patterns/tests.json").readText()) }

    @Test fun lintRejectsDangerous() = listOf("(a+)+b", "(a|b)*c", "(\\w+\\s?)+$", "(a)\\1", "(?=x)y", "a*b*c*d*").forEach { assertNotNull(it, lint(it)) }
    @Test fun lintAcceptsSafe() = listOf("you (have )?won .{0,40}(prize|gift)", "(ab|cd){2}", "[(+*]", "\\(a+\\)+", "\\bG-\\d{4,8}\\b").forEach { assertNull(it, lint(it)) }
    // From review: each branch of the scanner, and ways to hide a group from it.
    @Test fun lintRejectsEvasions() = listOf("(a|b){2,}", "(a+){1,5}b", "((a+))+b", "(?<=x)y", "\\k<n>",
        "(a|a[a[b](])+b", "(a|aa[a[b])(])+b", "(a|aa\\Q(\\E)+b", "(?x)(a +) +b", "(a|a){25}b", "(\\w+\\s?){12}$", "(a+){1}{2,}b", "\\\\(?=x)y", "(a|aa[](])+b", "(a|aa[^](])+b").forEach { assertNotNull(it, lint(it)) }
    @Test fun lintAcceptsOptionalGroup() = listOf("(a|b){0,1}", "(?:ab|cd)?").forEach { assertNull(it, lint(it)) }
    // Every block rule is pinned by a vector, so breaking one fails a test.
    @Test fun everyBlockRuleHasAVector() {
        val bodies = (0 until vectors.length()).map { vectors.getJSONObject(it) }.filter { it.getString("expect") == "block" }.map { it.getString("body") }
        rules.filter { it.action == Action.BLOCK }.forEach { r ->
            val p = java.util.regex.Pattern.compile(r.pattern, Rules.FLAGS)
            assertTrue(r.note ?: r.pattern, bodies.any { p.matcher(it).find() })
        }
    }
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
