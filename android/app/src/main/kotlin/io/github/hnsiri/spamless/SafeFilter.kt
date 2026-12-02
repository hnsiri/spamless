package io.github.hnsiri.spamless

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.concurrent.TimeoutException
import java.util.regex.Matcher
import java.util.regex.Pattern

object SafeFilter {
    const val BUDGET_MS = 500L
    const val STRESS_MS = 100L

    // Daemon threads, so a runaway match never keeps the process (or a JVM test run) alive.
    private val pool = Executors.newCachedThreadPool { Thread(it, "spamless-match").apply { isDaemon = true } }

    // ponytail: ASCII only, so Persian patterns aren't stressed. Persian units made an English community rule
    // with `\b` too slow on CI's Android 14 emulator (Task 7); the 500 ms filter budget is the backstop.
    private val UNITS = listOf("a", "1", " ", "a1", "ab ")
    // Short to long, each about 1.2x the last, so a runaway match is caught early and its orphaned
    // thread stays short, even for exponential patterns.
    internal val LENGTHS = generateSequence(8) { maxOf(it + 2, it * 6 / 5) }.takeWhile { it < Rules.MAX_BODY }.toList() + Rules.MAX_BODY

    /** [decide] within [BUDGET_MS]: ALLOW unless a block rule decides. */
    fun check(rules: List<Rule>, sender: String?, body: String?, onSlowRule: (Rule) -> Unit): Verdict =
        if (decide(rules, sender, body, onSlowRule)?.action == Action.BLOCK) Verdict.BLOCK else Verdict.ALLOW

    /**
     * The rule that decides, within [BUDGET_MS]; any error or timeout returns null (allow). [onSlowRule] gets
     * the rule that crashed, or that alone ran for half the budget; an overrun spread over many rules blames none.
     * ponytail: in Test a message a timeout reads as "no rule matches"; the slow rule is disabled and the result says so.
     */
    fun decide(rules: List<Rule>, sender: String?, body: String?, onSlowRule: (Rule) -> Unit): Rule? {
        val progress = Progress()
        return try {
            pool.submit<Rule?> { decide(CompiledRules(rules), sender, body, progress) }.get(BUDGET_MS, MILLISECONDS)
        } catch (e: TimeoutException) {
            // ponytail: a timed-out ICU match can't be interrupted and keeps running to the end; the rule is disabled so it happens once
            val i = progress.index
            val ranMs = (System.nanoTime() - progress.since) / 1_000_000
            if (i >= 0 && ranMs >= BUDGET_MS / 2) report(onSlowRule, rules[i])
            null
        } catch (e: ExecutionException) {
            // The match threw (e.g. a stack overflow on long text): evaluation stopped on this rule.
            progress.index.let { if (it >= 0) report(onSlowRule, rules[it]) }
            null
        } catch (e: Throwable) {
            // Includes Errors such as OutOfMemoryError when no thread can be started.
            null
        }
    }

    // The message is still allowed if the callback fails; the rule is reported again next time.
    private fun report(onSlowRule: (Rule) -> Unit, rule: Rule) {
        runCatching { onSlowRule(rule) }
    }

    /**
     * True if any stress string takes longer than [STRESS_MS] on this device's regex engine twice in a row, or
     * the match fails (a stack overflow on long text): either way the rule would only ever fail open.
     * The pattern must already pass [Rules.validate]. [find] is replaced only by tests, to simulate a stall.
     */
    fun isTooSlow(pattern: String, find: (Matcher) -> Boolean = { it.find() }): Boolean {
        val compiled = Pattern.compile(pattern, Rules.FLAGS)
        for (n in LENGTHS) for (unit in UNITS) {
            val stress = unit.repeat(n / unit.length + 1).take(n) + "!"
            // A timeout gets one retry: a slow pattern is slow every time, a stall (GC, a busy phone) isn't.
            // ponytail: a really slow pattern leaves two orphaned matches running instead of one.
            for (attempt in 1..2) try {
                pool.submit<Boolean> { find(compiled.matcher(stress)) }.get(STRESS_MS, MILLISECONDS)
                break
            } catch (e: TimeoutException) {
                if (attempt == 2) return true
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
