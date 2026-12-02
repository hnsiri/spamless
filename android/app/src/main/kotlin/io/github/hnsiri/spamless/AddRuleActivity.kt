package io.github.hnsiri.spamless

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast

/**
 * Add a rule to the Block or Allow list (extra [EXTRA_ACTION]). Also the share target: a shared text opens it as
 * Block, Message, Pattern, with a suggested pattern. Text typed or shared here is never stored or logged.
 */
class AddRuleActivity : Activity() {
    private val store by lazy { Store(this) }
    private var action = Action.BLOCK
    private var shared = false

    private val text by lazy { findViewById<EditText>(R.id.text) }
    private val error by lazy { findViewById<TextView>(R.id.error) }
    private val match by lazy { findViewById<RadioGroup>(R.id.match) }
    private val matchHint by lazy { findViewById<TextView>(R.id.matchHint) }
    private val field by lazy { findViewById<RadioGroup>(R.id.field) }
    private val add by lazy { findViewById<Button>(R.id.add) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_rule)
        text.isSaveEnabled = false // not kept, even across a rotation

        match.setOnCheckedChangeListener { _, id ->
            matchHint.setText(when (id) {
                R.id.wholeWord -> R.string.match_whole_word_hint
                R.id.pattern -> R.string.match_pattern_hint
                else -> R.string.match_contains_hint
            })
            error.showError(null)
        }
        match.check(R.id.contains)
        field.check(R.id.body)
        text.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                add.isEnabled = !s.isNullOrBlank()
                error.showError(null)
            }
        })
        add.isEnabled = false

        // A share is always Block, Message, Pattern: shared text has no sender, and any extra is ignored.
        val sharedText = intent.takeIf { it.action == Intent.ACTION_SEND }?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        shared = sharedText != null
        action = if (shared) Action.BLOCK else actionFrom(intent.getStringExtra(EXTRA_ACTION))
        if (!sharedText.isNullOrBlank()) {
            match.check(R.id.pattern)
            text.setText(suggestPattern(sharedText))
            findViewById<TextView>(R.id.shareHint).visibility = TextView.VISIBLE
        }
        findViewById<TextView>(R.id.title).setText(if (action == Action.BLOCK) R.string.add_block_title else R.string.add_allow_title)
        findViewById<Button>(R.id.cancel).setOnClickListener { finish() }
        add.setOnClickListener { addRule() }
        text.requestFocus()
    }

    private fun addRule() {
        val m = when (match.checkedRadioButtonId) {
            R.id.wholeWord -> Match.WHOLE_WORD
            R.id.pattern -> Match.PATTERN
            else -> Match.CONTAINS
        }
        val f = if (field.checkedRadioButtonId == R.id.sender) Field.SENDER else Field.BODY
        val (rule, reason) = ruleFromInput(text.text.toString(), m, action, f)
        if (rule == null) return error.showError(reason)
        if (rule in store.userRules) return error.showError(getString(R.string.error_duplicate))
        add.busy(R.string.checking)
        text.isEnabled = false // typing would turn Add back on and start a second check
        background {
            // isTooSlow needs a pattern that passed validate, as ruleFromInput checked. An error counts as slow.
            val slow = runCatching { SafeFilter.isTooSlow(rule.pattern) }.getOrDefault(true)
            ui {
                add.done(R.string.add)
                text.isEnabled = true
                if (slow) return@ui error.showError(getString(R.string.error_too_slow))
                val rules = store.userRules + rule
                // Over the list limits, the saved list would stop parsing and filtering would turn off.
                if (runCatching { Rules.parseList(Rules.toJson(rules)) }.isFailure) {
                    return@ui error.showError(getString(R.string.error_full))
                }
                store.userRules = rules
                // From a share there's no list on screen to show the new rule, so say where it went.
                if (shared) Toast.makeText(this, if (action == Action.BLOCK) R.string.added_block else R.string.added_allow, Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}
