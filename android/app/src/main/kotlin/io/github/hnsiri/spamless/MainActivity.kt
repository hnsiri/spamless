package io.github.hnsiri.spamless

import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** The one screen. Message text typed or shared here is never stored or logged. */
class MainActivity : Activity() {
    private val store by lazy { Store(this) }
    // This session's Update errors, by language; cleared by the next Update.
    private val listErrors = mutableMapOf<String, String>()

    private val access by lazy { findViewById<TextView>(R.id.access) }
    private val grant by lazy { findViewById<Button>(R.id.grant) }
    private val restricted by lazy { findViewById<TextView>(R.id.restricted) }
    private val watching by lazy { findViewById<TextView>(R.id.watching) }
    private val count by lazy { findViewById<TextView>(R.id.count) }
    private val markRead by lazy { findViewById<Switch>(R.id.markRead) }
    private val rules by lazy { findViewById<LinearLayout>(R.id.rules) }
    private val rulesEmpty by lazy { findViewById<TextView>(R.id.rulesEmpty) }
    private val pattern by lazy { findViewById<EditText>(R.id.pattern) }
    private val shareHint by lazy { findViewById<TextView>(R.id.shareHint) }
    private val action by lazy { findViewById<RadioGroup>(R.id.action) }
    private val field by lazy { findViewById<RadioGroup>(R.id.field) }
    private val wholeWordBox by lazy { findViewById<CheckBox>(R.id.wholeWord) }
    private val add by lazy { findViewById<Button>(R.id.add) }
    private val testSender by lazy { findViewById<EditText>(R.id.testSender) }
    private val testMessage by lazy { findViewById<EditText>(R.id.testMessage) }
    private val test by lazy { findViewById<Button>(R.id.test) }
    private val testResult by lazy { findViewById<TextView>(R.id.testResult) }
    private val languages by lazy { findViewById<LinearLayout>(R.id.languages) }
    private val baseUrl by lazy { findViewById<EditText>(R.id.baseUrl) }
    private val update by lazy { findViewById<Button>(R.id.update) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Message text is never kept, not even across a rotation.
        for (v in listOf(pattern, testSender, testMessage)) v.isSaveEnabled = false

        // Some phones lack this screen; the hint below still says where to look.
        grant.setOnClickListener { runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
        findViewById<Button>(R.id.reset).setOnClickListener { store.resetBlocked(); refresh() }
        markRead.setOnCheckedChangeListener { _, on -> store.markRead = on }
        add.setOnClickListener { addRule() }
        test.setOnClickListener { testMessage() }
        update.setOnClickListener { updateLists() }
        baseUrl.setText(store.communityBaseUrl)
        handleShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    // The listener counts and disables rules while this screen is open. Held here: prefs keep listeners weakly.
    private val onStoreChange = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "blocked_count" -> count.text = getString(R.string.blocked_count, store.blockedCount)
            "disabled_patterns" -> showRules()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        store.prefs.registerOnSharedPreferenceChangeListener(onStoreChange)
    }

    override fun onPause() {
        store.prefs.unregisterOnSharedPreferenceChangeListener(onStoreChange)
        super.onPause()
    }

    private fun refresh() {
        val granted = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, SpamListener::class.java))
        access.setText(if (granted) R.string.access_on else R.string.access_off)
        grant.visibility = if (granted) View.GONE else View.VISIBLE
        restricted.visibility = grant.visibility
        val sms = runCatching {
            val pkg = Telephony.Sms.getDefaultSmsPackage(this)!!
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
        watching.text = if (sms != null) getString(R.string.watching, sms) else getString(R.string.watching_none)
        count.text = getString(R.string.blocked_count, store.blockedCount)
        markRead.isChecked = store.markRead
        showRules()
        showLanguages()
    }

    private fun showRules() {
        rules.removeAllViews()
        val list = store.userRules
        val off = store.disabledPatterns
        rulesEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        for (rule in list) {
            val row = layoutInflater.inflate(R.layout.rule_row, rules, false)
            val text = describe(rule)
            row.findViewById<TextView>(R.id.ruleText).text =
                if (rule.pattern in off) getString(R.string.rule_disabled, text) else text
            row.findViewById<ImageButton>(R.id.ruleDelete).apply {
                contentDescription = getString(R.string.delete_rule, text)
                setOnClickListener { store.deleteUserRule(rule); showRules() }
            }
            rules.addView(row)
        }
    }

    /** "Block · message · <pattern>", with a whole-word pattern shown unwrapped. */
    private fun describe(rule: Rule): String {
        val p = rule.pattern
        val shown = if (p.startsWith(WHOLE_WORD_START) && p.endsWith(WHOLE_WORD_END))
            getString(R.string.whole_word_prefix, p.removeSurrounding(WHOLE_WORD_START, WHOLE_WORD_END)) else p
        val a = getString(if (rule.action == Action.BLOCK) R.string.action_block else R.string.action_allow)
        val f = getString(if (rule.field == Field.BODY) R.string.field_body else R.string.field_sender)
        return listOfNotNull(a, f, shown, rule.note).joinToString(" · ")
    }

    private fun showLanguages() {
        languages.removeAllViews()
        val ticked = store.languages
        for (lang in Store.LANGUAGES) {
            languages.addView(CheckBox(this).apply {
                text = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH)
                minHeight = (48 * resources.displayMetrics.density).toInt()
                isChecked = lang in ticked
                setOnCheckedChangeListener { _, on ->
                    store.languages = if (on) store.languages + lang else store.languages - lang
                }
            })
            languages.addView(TextView(this).apply {
                setTextAppearance(android.R.style.TextAppearance_DeviceDefault_Small)
                text = listErrors[lang]?.let { getString(R.string.list_error, it) } ?: listStatus(lang)
            })
        }
    }

    private fun listStatus(lang: String): String {
        val at = store.communityUpdatedAt(lang)
        if (at == 0L) return getString(R.string.list_never)
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))
        val n = store.communityRules(lang).size
        return resources.getQuantityString(R.plurals.list_status, n, n, date)
    }

    private fun addRule() {
        val raw = pattern.text.toString().trim()
        val rule = Rule(
            if (action.checkedRadioButtonId == R.id.allow) Action.ALLOW else Action.BLOCK,
            if (field.checkedRadioButtonId == R.id.sender) Field.SENDER else Field.BODY,
            if (wholeWordBox.isChecked) wholeWord(raw) else raw,
        )
        // The raw text first, so a blank box says "empty"; then the saved pattern, wrapper included.
        val reason = Rules.validate(rule.copy(pattern = raw)) ?: Rules.validate(rule)
            ?: if (rule in store.userRules) getString(R.string.error_duplicate) else null
        if (reason != null) return fail(reason)
        busy(add, R.string.checking)
        background {
            // isTooSlow needs a pattern that passed validate, as checked above.
            val slow = runCatching { SafeFilter.isTooSlow(rule.pattern) }.getOrDefault(true)
            ui {
                done(add, R.string.add_rule)
                if (slow) return@ui fail(getString(R.string.error_too_slow))
                val rules = store.userRules + rule
                // Over the list limits, the saved list would stop parsing and filtering would turn off.
                if (runCatching { Rules.parseList(Rules.toJson(rules)) }.isFailure) return@ui fail(getString(R.string.error_full))
                store.userRules = rules
                pattern.text.clear()
                pattern.error = null
                wholeWordBox.isChecked = false
                shareHint.visibility = View.GONE
                setIntent(Intent()) // a rotation after this must not fill in the shared text again
                showRules()
            }
        }
    }

    private fun fail(reason: String) {
        pattern.error = reason
        pattern.requestFocus()
    }

    private fun testMessage() {
        val message = testMessage.text.toString()
        if (message.isBlank()) {
            testMessage.error = getString(R.string.test_empty)
            testMessage.requestFocus()
            return
        }
        val sender = testSender.text.toString().trim().ifEmpty { null }
        busy(test, R.string.checking)
        background {
            // Same rules and time limit as the filter. A timeout reads as "no rule matches".
            val rule = runCatching { SafeFilter.decide(store.activeRules(), sender, message, store::onSlowRule) }.getOrNull()
            ui {
                done(test, R.string.test)
                testResult.text = when (rule?.action) {
                    Action.BLOCK -> getString(R.string.test_hidden, describe(rule))
                    Action.ALLOW -> getString(R.string.test_shown_by, describe(rule))
                    null -> getString(R.string.test_shown)
                }
                showRules() // a slow rule may have just been disabled
            }
        }
    }

    private fun updateLists() {
        // A cleared box brings back the default address; the list names are added after a "/".
        val base = baseUrl.text.toString().trim().ifEmpty { Store.DEFAULT_BASE_URL }.let { if (it.endsWith("/")) it else "$it/" }
        baseUrl.setText(base)
        store.communityBaseUrl = base
        val langs = store.languages
        listErrors.clear()
        if (langs.isEmpty()) {
            Store.LANGUAGES.forEach { listErrors[it] = getString(R.string.error_no_language) }
            return showLanguages()
        }
        busy(update, R.string.updating)
        background {
            // Each list is saved only after it downloads and passes every check; a failure keeps the old one.
            val errors = langs.associateWith { lang ->
                try {
                    store.saveCommunity(lang, SafeFilter.validateForDevice(download("$base$lang.json")))
                    null
                } catch (e: FetchException) {
                    e.message
                } catch (e: RuleListException) {
                    e.message
                } catch (e: Throwable) {
                    getString(R.string.error_download)
                }
            }
            ui {
                done(update, R.string.update)
                errors.forEach { (lang, error) -> if (error != null) listErrors[lang] = error }
                showLanguages()
            }
        }
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (text.isNullOrBlank()) return
        pattern.setText(suggestPattern(text))
        action.check(R.id.block)
        field.check(R.id.body)
        wholeWordBox.isChecked = false
        shareHint.visibility = View.VISIBLE
        pattern.requestFocus()
        // Scroll so the rule's label above the box shows too.
        pattern.post { findViewById<ScrollView>(R.id.scroll).smoothScrollTo(0, maxOf(0, pattern.top - pattern.height)) }
    }

    private fun busy(button: Button, label: Int) {
        button.isEnabled = false
        button.setText(label)
    }

    private fun done(button: Button, label: Int) {
        button.isEnabled = true
        button.setText(label)
    }

    // Matching and downloads run off the main thread. Errors are caught by each caller.
    private fun background(work: () -> Unit) = Thread { runCatching(work) }.start()

    private fun ui(work: () -> Unit) = runOnUiThread { if (!isDestroyed) work() }
}
