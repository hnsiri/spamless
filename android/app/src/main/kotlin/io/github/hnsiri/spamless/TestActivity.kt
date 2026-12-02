package io.github.hnsiri.spamless

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView

/** Test a message against the same rules and time limit as the filter. Nothing typed here is stored or logged. */
class TestActivity : Activity() {
    private val store by lazy { Store(this) }
    private val sender by lazy { findViewById<EditText>(R.id.sender) }
    private val message by lazy { findViewById<EditText>(R.id.message) }
    private val error by lazy { findViewById<TextView>(R.id.error) }
    private val run by lazy { findViewById<Button>(R.id.run) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_test)
        topBar(getString(R.string.test_title))
        // Message text is never kept, not even across a rotation.
        sender.isSaveEnabled = false
        message.isSaveEnabled = false
        run.setOnClickListener { test() }
    }

    /** How the deciding rule reads: its text (or pattern), then its note. */
    private fun ruleLabel(rule: Rule) = listOfNotNull(describe(rule.pattern).second, rule.note).joinToString(" · ")

    private fun test() {
        val body = message.text.toString()
        if (body.isBlank()) {
            error.showError(getString(R.string.test_empty))
            message.requestFocus()
            return
        }
        error.showError(null)
        val from = sender.text.toString().trim().ifEmpty { null }
        run.busy(R.string.checking)
        val offBefore = store.disabledPatterns
        background {
            // Same rules and time limit as the filter. A timeout reads as "no rule matches".
            val rule = runCatching { SafeFilter.decide(store.activeRules(), from, body, store::onSlowRule) }.getOrNull()
            // The rule lists are on other screens, so say here if this test turned a slow rule off.
            val turnedOff = store.disabledPatterns != offBefore
            ui {
                run.done(R.string.test)
                val blocked = rule?.action == Action.BLOCK
                val verdict = when {
                    rule == null -> getString(R.string.test_allowed)
                    blocked -> getString(R.string.test_blocked, ruleLabel(rule))
                    else -> getString(R.string.test_allowed_by, ruleLabel(rule))
                }
                findViewById<TextView>(R.id.result).text =
                    if (turnedOff) getString(R.string.test_rule_turned_off, verdict) else verdict
                findViewById<ImageView>(R.id.resultIcon).apply {
                    setImageResource(if (blocked) R.drawable.ic_block else R.drawable.ic_allow)
                    imageTintList = getColorStateList(if (blocked) R.color.icon_block else R.color.icon_allow)
                }
                findViewById<View>(R.id.resultCard).visibility = View.VISIBLE
            }
        }
    }
}
