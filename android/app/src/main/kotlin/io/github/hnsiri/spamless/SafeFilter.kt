package io.github.hnsiri.spamless

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

object SafeFilter {
    const val BUDGET_MS = 500L
    const val STRESS_MS = 100L

    // Daemon threads, so a runaway match never keeps the process (or a JVM test run) alive.
    private val pool = Executors.newCachedThreadPool { Thread(it, "spamless-match").apply { isDaemon = true } }

    private val UNITS = listOf("a", "1", " ", "a1", "ab ")
    // Short to long, so a runaway match is caught early and its orphaned thread stays short.
    private val LENGTHS = (8..28 step 2) + listOf(64, 128, 256, 512, 1024, 2000)

    /** Evaluates within [BUDGET_MS]. Any error or timeout allows the message; a timeout reports the rule it was on. */
    fun check(rules: List<Rule>, sender: String?, body: String?, onSlowRule: (Rule) -> Unit): Verdict {
        val progress = AtomicInteger(-1)
        return try {
            pool.submit<Verdict> { evaluate(CompiledRules(rules), sender, body, progress) }.get(BUDGET_MS, MILLISECONDS)
        } catch (e: TimeoutException) {
            // ponytail: a timed-out ICU match can't be interrupted and keeps running to the end; the rule is disabled so it happens once
            val i = progress.get()
            // The message is still allowed if the callback fails; the rule is reported again next time.
            if (i >= 0) runCatching { onSlowRule(rules[i]) }
            Verdict.ALLOW
        } catch (e: Exception) {
            Verdict.ALLOW
        }
    }

    /**
     * True if any stress string takes longer than [STRESS_MS] on this device's regex engine, or the match
     * fails (a stack overflow on long text): either way the rule would only ever fail open.
     */
    fun isTooSlow(pattern: String): Boolean {
        val compiled = Pattern.compile(pattern, Rules.FLAGS)
        for (n in LENGTHS) for (unit in UNITS) {
            val stress = unit.repeat(n / unit.length + 1).take(n) + "!"
            try {
                pool.submit<Boolean> { compiled.matcher(stress).find() }.get(STRESS_MS, MILLISECONDS)
            } catch (e: Exception) {
                return true
            }
        }
        return false
    }

    /** [Rules.parseList], then rejects the list at the first pattern that is too slow on this device. */
    fun validateForDevice(json: String): List<Rule> = Rules.parseList(json).onEach {
        if (isTooSlow(it.pattern)) throw RuleListException("Too slow: ${it.pattern}")
    }
}
