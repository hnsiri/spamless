package io.github.hnsiri.spamless

import android.content.Context
import java.util.Locale

/** Settings, rules and the blocked count, in SharedPreferences "spamless". No message content is stored. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("spamless", Context.MODE_PRIVATE)

    // A stored list that no longer parses reads as no rules: fail open.
    private fun rules(key: String): List<Rule> =
        prefs.getString(key, null)?.let { runCatching { Rules.parseList(it) }.getOrNull() } ?: emptyList()

    var userRules: List<Rule>
        get() = rules("user_rules")
        set(value) = prefs.edit().putString("user_rules", Rules.toJson(value)).apply()

    fun communityRules(lang: String): List<Rule> = rules("community_rules_$lang")

    /** When the [lang] list was last saved, in epoch ms; 0 = never. */
    fun communityUpdatedAt(lang: String): Long = prefs.getLong("community_updated_$lang", 0)

    var communityBaseUrl: String
        get() = prefs.getString("community_base_url", null) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString("community_base_url", value).apply()

    /** Ticked community lists; empty = off. Unset (first run): the phone's language if offered, else English. */
    var languages: Set<String>
        get() = prefs.getStringSet("languages", null)?.toSet()
            ?: setOf(Locale.getDefault().language.takeIf { it in LANGUAGES } ?: "en")
        set(value) = prefs.edit().putStringSet("languages", value).apply()

    val blockedCount: Int get() = prefs.getInt("blocked_count", 0)

    // Copied: SharedPreferences skips a write when given back the same Set it returned.
    val disabledPatterns: Set<String> get() = prefs.getStringSet("disabled_patterns", null)?.toSet() ?: emptySet()

    fun saveCommunity(lang: String, rules: List<Rule>) {
        prefs.edit()
            .putString("community_rules_$lang", Rules.toJson(rules))
            .putLong("community_updated_$lang", System.currentTimeMillis())
            .apply()
    }

    fun incrementBlocked() = prefs.edit().putInt("blocked_count", blockedCount + 1).apply()

    fun resetBlocked() = prefs.edit().putInt("blocked_count", 0).apply()

    // commit, not apply: if this is lost, the slow rule times out again on every message.
    fun disablePattern(pattern: String) {
        prefs.edit().putStringSet("disabled_patterns", disabledPatterns + pattern).commit()
    }

    fun activeRules(): List<Rule> {
        val off = disabledPatterns
        return (userRules + languages.flatMap(::communityRules)).filter { it.pattern !in off }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://raw.githubusercontent.com/hnsiri/spamless/main/patterns/"
        /** Languages with a list in patterns/. */
        val LANGUAGES = listOf("en", "fa")
    }
}
