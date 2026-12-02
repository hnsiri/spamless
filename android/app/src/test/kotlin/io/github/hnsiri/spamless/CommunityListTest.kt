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
 * 3 unbounded quantifiers, and an unbounded quantifier that can start the match (find-anywhere then rescans the
 * rest of the text from every position: quadratic). ponytail: a scanner, not a parser. What it can't scan reliably is rejected
 * outright: any `(?` group except `(?:` (lookarounds, flags such as `(?x)`, named groups), `\Q`, a `[`
 * inside a class, and a class that starts with `]` (a literal in Java).
 */
fun lint(pattern: String): String? {
    if ("\\Q" in pattern || "\\k<" in pattern) return "\\Q or a named backreference"
    if (Regex("""\\[1-9]""").containsMatchIn(pattern)) return "backreference"

    // atStart: the scanner is where a match can begin (pattern start, or a leading group or alternative).
    class Frame(val startable: Boolean, var hasQuant: Boolean = false, var hasAlt: Boolean = false)
    val stack = ArrayDeque(listOf(Frame(true)))
    var atStart = true
    var unbounded = 0
    val unboundedStart = "an unbounded quantifier at the start (put a word or \\b before it, or use one digit)"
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
                stack.addLast(Frame(atStart)); i += if (pattern.startsWith("(?:", i)) 3 else 1; continue
            }
            '|' -> { stack.last().hasAlt = true; atStart = stack.last().startable; i++; continue }
            ')' -> {
                val f = stack.removeLast(); i++
                val qs = quantifiers()
                if (qs.any { it.first } && (f.hasQuant || f.hasAlt)) return "nested quantifier"
                if (stack.isEmpty()) return "unbalanced parentheses"
                if (f.startable && qs.any { it.second }) return unboundedStart
                atStart = false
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
        val qs = quantifiers()
        if (qs.isNotEmpty()) stack.last().hasQuant = true
        if (atStart && qs.any { it.second }) return unboundedStart
        atStart = false
    }
    if (stack.size != 1) return "unbalanced parentheses"
    return if (unbounded > 3) "more than 3 unbounded quantifiers (use .{0,60}, not .*)" else null
}

class CommunityListTest {
    // One list per language: patterns/<lang>.json, with its vectors in patterns/<lang>.tests.json.
    private val dir = File("../../patterns")
    private val langs by lazy { dir.list()!!.filter { Regex("[a-z]{2}\\.json").matches(it) }.map { it.take(2) }.sorted() }
    private fun rules(lang: String) = Rules.parseList(File(dir, "$lang.json").readText())
    private fun vectors(lang: String) = JSONArray(File(dir, "$lang.tests.json").readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private val allRules by lazy { langs.flatMap { rules(it) } }

    @Test fun lintRejectsDangerous() = listOf("(a+)+b", "(a|b)*c", "(\\w+\\s?)+$", "(a)\\1", "(?=x)y", "a*b*c*d*").forEach { assertNotNull(it, lint(it)) }
    @Test fun lintAcceptsSafe() = listOf("you (have )?won .{0,40}(prize|gift)", "(ab|cd){2}", "[(+*]", "\\(a+\\)+", "\\bG-\\d{4,8}\\b").forEach { assertNull(it, lint(it)) }
    // From review: each branch of the scanner, and ways to hide a group from it.
    @Test fun lintRejectsEvasions() = listOf("(a|b){2,}", "(a+){1,5}b", "((a+))+b", "(?<=x)y", "\\k<n>",
        "(a|a[a[b](])+b", "(a|aa[a[b])(])+b", "(a|aa\\Q(\\E)+b", "(?x)(a +) +b", "(a|a){25}b", "(\\w+\\s?){12}$", "(a+){1}{2,}b", "\\\\(?=x)y", "(a|aa[](])+b", "(a|aa[^](])+b").forEach { assertNotNull(it, lint(it)) }
    // An unbounded quantifier that can start the match rescans the rest of the text from every position: quadratic.
    @Test fun lintRejectsUnboundedStart() = listOf("\\d+%", "[0-9]+ off", "(ab|[0-9]+%)x", "(?:a|b+c)", "(ab)+c", "x|y*z", "a+?b").forEach { assertNotNull(it, lint(it)) }
    @Test fun lintAcceptsUnboundedAfterTheStart() = listOf("x\\d+%", "(^|[^a-z])\\d+%", "\\b\\d+%", ".{0,60}x", "(ab|cd)\\d+%", "[0-9][ %]{0,2}off").forEach { assertNull(it, lint(it)) }
    @Test fun lintAcceptsOptionalGroup() = listOf("(a|b){0,1}", "(?:ab|cd)?").forEach { assertNull(it, lint(it)) }
    @Test fun languages() {
        assertEquals(listOf("en", "fa"), langs)
        assertEquals(langs, Store.LANGUAGES) // the app offers exactly these
    }
    // English needs 20 rules (plan); other languages start smaller, from what their data supports.
    @Test fun seedListSize() = langs.forEach { assertTrue(it, rules(it).size in (if (it == "en") 20 else 10)..Rules.MAX_RULES) }
    @Test fun everyRuleHasANote() = allRules.forEach { assertFalse(it.pattern, it.note.isNullOrBlank()) }
    @Test fun everyPatternPassesLint() = allRules.forEach { assertNull(it.pattern, lint(it.pattern)) }
    @Test fun noPatternIsSlow() = allRules.forEach { assertFalse(it.pattern, SafeFilter.isTooSlow(it.pattern)) }
    @Test fun vectorsCoverBothOutcomes() = langs.forEach { l ->
        val expects = vectors(l).map { it.getString("expect") }
        assertTrue(l, expects.count { it == "block" } >= 10 && expects.count { it == "allow" } >= 10)
    }
    // Each language's vectors pass with its own list, and with every list at once (a user can tick several).
    @Test fun everyVectorPasses() {
        val all = CompiledRules(allRules)
        langs.forEach { l -> val own = CompiledRules(rules(l)); vectors(l).forEach { v ->
            val expect = Verdict.valueOf(v.getString("expect").uppercase())
            assertEquals("$l $v", expect, evaluate(own, v.optString("sender", null), v.getString("body")))
            assertEquals("$l, all lists: $v", expect, evaluate(all, v.optString("sender", null), v.getString("body")))
        } }
    }
    // Every block rule is pinned by a vector in its own language, so breaking one fails a test.
    @Test fun everyBlockRuleHasAVector() = langs.forEach { l ->
        val blocked = vectors(l).filter { it.getString("expect") == "block" }
        rules(l).filter { it.action == Action.BLOCK }.forEach { r ->
            val p = java.util.regex.Pattern.compile(r.pattern, Rules.FLAGS)
            val key = if (r.field == Field.SENDER) "sender" else "body"
            assertTrue("$l: ${r.note ?: r.pattern}", blocked.any { v -> (v.opt(key) as? String)?.let { p.matcher(it).find() } == true })
        }
    }
}
