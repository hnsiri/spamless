package io.github.hnsiri.spamless

import android.content.Context
import java.util.Locale

/** Settings, rules and the blocked count, in SharedPreferences "spamless". No message content is stored. */
class Store(context: Context) {
    // Internal so the screen can watch for changes; the listener service runs in the same process.
    internal val prefs = context.getSharedPreferences("spamless", Context.MODE_PRIVATE)

    /** The stored list; none saved = empty; null = saved but no longer parses. */
    private fun read(key: String): List<Rule>? {
        val json = prefs.getString(key, null) ?: return emptyList()
        return runCatching { Rules.parseList(json) }.getOrNull()
    }

    // A stored list that no longer parses reads as no rules: fail open.
    private fun rules(key: String): List<Rule> = read(key) ?: emptyList()

    var userRules: List<Rule>
        get() = rules("user_rules")
        set(value) = prefs.edit().putString("user_rules", Rules.toJson(value)).apply()

    /** Also clears the rule's disabled mark, so it isn't still disabled if the user adds it again. */
    fun deleteUserRule(rule: Rule) {
        userRules = userRules - rule
        prefs.edit().putStringSet("disabled_patterns", disabledPatterns - rule.pattern).apply()
    }

    fun communityRules(lang: String): List<Rule> = rules("community_rules_$lang")

    /** When the [lang] list was last saved, in epoch ms; 0 = never. */
    fun communityUpdatedAt(lang: String): Long = prefs.getLong("community_updated_$lang", 0)

    var communityBaseUrl: String
        get() = prefs.getString("community_base_url", null) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString("community_base_url", value).apply()

    /** Ticked community lists; empty = off. Unset (first run): the phone's language if offered, else English. */
    var languages: Set<String>
        get() = prefs.getStringSet("languages", null)
            ?: setOf(Locale.getDefault().language.takeIf { it in LANGUAGES } ?: "en")
        set(value) = prefs.edit().putStringSet("languages", value).apply()

    /** Also mark hidden spam as read. Off by default: a message hidden by mistake would then not show as unread. */
    var markRead: Boolean
        get() = prefs.getBoolean("mark_read", false)
        set(value) = prefs.edit().putBoolean("mark_read", value).apply()

    val blockedCount: Int get() = prefs.getInt("blocked_count", 0)

    val disabledPatterns: Set<String> get() = prefs.getStringSet("disabled_patterns", null) ?: emptySet()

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

    /** For [SafeFilter]'s slow-rule callback. Never an allow rule: disabling it would block the messages it protects. */
    fun onSlowRule(rule: Rule) {
        if (rule.action == Action.BLOCK) disablePattern(rule.pattern)
    }

    /** User rules plus every ticked list, minus disabled patterns. None if any of those lists is unreadable,
     *  because it may hold the allow rules that the others' block rules need. */
    fun activeRules(): List<Rule> {
        val keys = listOf("user_rules") + languages.map { "community_rules_$it" }
        val all = keys.flatMap { read(it) ?: return emptyList() }
        val off = disabledPatterns
        return all.filter { it.pattern !in off }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://raw.githubusercontent.com/hnsiri/spamless/main/patterns/"
        /** Languages with a list in patterns/. */
        val LANGUAGES = listOf("en", "fa")
    }
}
