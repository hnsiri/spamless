package io.github.hnsiri.spamless

import java.util.regex.Pattern

enum class Verdict { BLOCK, ALLOW }

/** Compiles the rules once. Rules that fail to compile are dropped; each kept rule remembers its index in [rules]. */
class CompiledRules(rules: List<Rule>) {
    internal class Entry(val index: Int, val rule: Rule, val pattern: Pattern)

    internal val entries: List<Entry> = rules.mapIndexedNotNull { i, rule ->
        try {
            Entry(i, rule, Pattern.compile(rule.pattern, Rules.FLAGS))
        } catch (e: Exception) {
            null
        }
    }
}

/** Which rule [evaluate] is matching (index in the original list, -1 before the first) and since when. */
class Progress {
    // Written since-then-index and read index-then-since, so a torn read can only make a rule look younger.
    @Volatile var since = 0L
    @Volatile var index = -1
}

/** The first allow rule that matches; else the first block rule that matches; else null. Missing text never matches. */
fun decide(compiled: CompiledRules, sender: String?, body: String?, progress: Progress? = null): Rule? {
    val text = body?.take(Rules.MAX_BODY)
    fun first(action: Action) = compiled.entries.firstOrNull { e ->
        if (e.rule.action != action) return@firstOrNull false
        val input = (if (e.rule.field == Field.SENDER) sender else text) ?: return@firstOrNull false
        progress?.run { since = System.nanoTime(); index = e.index }
        e.pattern.matcher(input).find()
    }?.rule
    return first(Action.ALLOW) ?: first(Action.BLOCK)
}

/** Any allow rule matches → ALLOW; else any block rule matches → BLOCK; else ALLOW. */
fun evaluate(compiled: CompiledRules, sender: String?, body: String?, progress: Progress? = null): Verdict =
    if (decide(compiled, sender, body, progress)?.action == Action.BLOCK) Verdict.BLOCK else Verdict.ALLOW
