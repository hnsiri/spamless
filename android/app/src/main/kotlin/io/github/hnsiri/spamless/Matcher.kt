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

/** Any allow rule matches → ALLOW; else any block rule matches → BLOCK; else ALLOW. Missing text never matches. */
fun evaluate(compiled: CompiledRules, sender: String?, body: String?, progress: Progress? = null): Verdict {
    val text = body?.take(Rules.MAX_BODY)
    fun matches(action: Action) = compiled.entries.any { e ->
        if (e.rule.action != action) return@any false
        val input = (if (e.rule.field == Field.SENDER) sender else text) ?: return@any false
        progress?.run { since = System.nanoTime(); index = e.index }
        e.pattern.matcher(input).find()
    }
    return when {
        matches(Action.ALLOW) -> Verdict.ALLOW
        matches(Action.BLOCK) -> Verdict.BLOCK
        else -> Verdict.ALLOW
    }
}
