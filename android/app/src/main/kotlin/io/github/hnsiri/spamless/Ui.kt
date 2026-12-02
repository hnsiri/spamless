package io.github.hnsiri.spamless

import android.app.Activity
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView

/** Which list a Rules or Add screen is for: an [Action] name. */
const val EXTRA_ACTION = "action"

fun actionFrom(name: String?): Action = if (name == Action.ALLOW.name) Action.ALLOW else Action.BLOCK

/** How a rule reads on screen: its text (or pattern), then its note. */
fun ruleLabel(rule: Rule): String = listOfNotNull(describe(rule.pattern).second, rule.note).joinToString(" · ")

/** A sub-screen's top bar (layout/top_bar): back, the title, and + when [onAdd] is given. */
fun Activity.topBar(title: CharSequence, onAdd: (() -> Unit)? = null) {
    findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }
    findViewById<TextView>(R.id.title).text = title
    if (onAdd != null) findViewById<ImageButton>(R.id.plus).apply {
        visibility = View.VISIBLE
        setOnClickListener { onAdd() }
    }
}

// Matching and downloads run off the main thread. Errors are caught by each caller.
fun background(work: () -> Unit) = Thread { runCatching(work) }.start()

fun Activity.ui(work: () -> Unit) = runOnUiThread { if (!isDestroyed) work() }

fun Button.busy(label: Int) {
    isEnabled = false
    setText(label)
}

fun Button.done(label: Int) {
    isEnabled = true
    setText(label)
}

/** Shows [message] under a field, or hides the line when it's null. */
fun TextView.showError(message: String?) {
    text = message
    visibility = if (message == null) View.GONE else View.VISIBLE
}
