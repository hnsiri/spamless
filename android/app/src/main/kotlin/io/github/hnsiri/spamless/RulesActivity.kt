package io.github.hnsiri.spamless

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** The user's Block list or Allow list (extra [EXTRA_ACTION]). */
class RulesActivity : Activity() {
    private val store by lazy { Store(this) }
    private val action by lazy { actionFrom(intent.getStringExtra(EXTRA_ACTION)) }
    private val rules by lazy { findViewById<LinearLayout>(R.id.rules) }
    private val empty by lazy { findViewById<TextView>(R.id.empty) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rules)
        val block = action == Action.BLOCK
        topBar(getString(if (block) R.string.block_list else R.string.allow_list)) {
            startActivity(Intent(this, AddRuleActivity::class.java).putExtra(EXTRA_ACTION, action.name))
        }
        findViewById<TextView>(R.id.footer).setText(if (block) R.string.block_footer else R.string.allow_footer)
    }

    // Test a message and the filter disable slow rules while this screen is open; deletes land here too.
    private val onStoreChange = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "user_rules" || key == "disabled_patterns") show()
    }

    override fun onResume() {
        super.onResume()
        show()
        store.prefs.registerOnSharedPreferenceChangeListener(onStoreChange)
    }

    override fun onPause() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(onStoreChange)
        super.onPause()
    }

    private fun show() {
        rules.removeAllViews()
        val list = store.userRules.filter { it.action == action }
        val off = store.disabledPatterns
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        rules.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        for ((i, rule) in list.withIndex()) {
            if (i > 0) rules.addView(layoutInflater.inflate(R.layout.divider, rules, false))
            val row = layoutInflater.inflate(R.layout.rule_row, rules, false)
            val (match, text) = describe(rule.pattern)
            row.findViewById<TextView>(R.id.ruleText).text = text
            val detail = listOfNotNull(
                when (match) {
                    Match.WHOLE_WORD -> getString(R.string.kind_whole_word)
                    Match.PATTERN -> getString(R.string.kind_pattern)
                    Match.CONTAINS -> null
                },
                if (rule.field == Field.SENDER) getString(R.string.in_sender) else null,
                rule.note,
                if (rule.pattern in off) getString(R.string.rule_disabled) else null,
            ).joinToString(" · ")
            row.findViewById<TextView>(R.id.ruleDetail).apply {
                this.text = detail
                visibility = if (detail.isEmpty()) View.GONE else View.VISIBLE
            }
            row.findViewById<View>(R.id.ruleDelete).setOnClickListener { confirmDelete(rule) }
            row.setOnLongClickListener { confirmDelete(rule); true }
            rules.addView(row)
        }
    }

    private fun confirmDelete(rule: Rule) {
        AlertDialog.Builder(this)
            .setMessage(R.string.delete_confirm)
            .setPositiveButton(R.string.delete) { _, _ -> store.deleteUserRule(rule) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
