package io.github.hnsiri.spamless

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Shared lists: a switch per language, the list address and Update lists. */
class ListsActivity : Activity() {
    private val store by lazy { Store(this) }
    // This session's Update errors, by language; cleared by the next Update.
    private val listErrors = mutableMapOf<String, String>()

    private val languages by lazy { findViewById<LinearLayout>(R.id.languages) }
    private val baseUrl by lazy { findViewById<EditText>(R.id.baseUrl) }
    private val update by lazy { findViewById<Button>(R.id.update) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lists)
        topBar(getString(R.string.shared_lists))
        baseUrl.setText(store.communityBaseUrl)
        update.setOnClickListener { updateLists() }
    }

    override fun onResume() {
        super.onResume()
        showLanguages()
    }

    private fun showLanguages() {
        languages.removeAllViews()
        val ticked = store.languages
        for ((i, lang) in Store.LANGUAGES.withIndex()) {
            if (i > 0) languages.addView(layoutInflater.inflate(R.layout.divider, languages, false))
            val row = layoutInflater.inflate(R.layout.language_row, languages, false)
            row.findViewById<Switch>(R.id.language).apply {
                text = Locale.forLanguageTag(lang).getDisplayLanguage(Locale.ENGLISH)
                isChecked = lang in ticked
                setOnCheckedChangeListener { _, on ->
                    store.languages = if (on) store.languages + lang else store.languages - lang
                }
            }
            row.findViewById<TextView>(R.id.status).text =
                listErrors[lang]?.let { getString(R.string.list_error, it) } ?: listStatus(lang)
            languages.addView(row)
        }
    }

    private fun listStatus(lang: String): String {
        val at = store.communityUpdatedAt(lang)
        if (at == 0L) return getString(R.string.list_never)
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))
        val n = store.communityRules(lang).size
        return resources.getQuantityString(R.plurals.list_status, n, n, date)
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
        update.busy(R.string.updating)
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
                update.done(R.string.update)
                errors.forEach { (lang, error) -> if (error != null) listErrors[lang] = error }
                showLanguages()
            }
        }
    }
}
