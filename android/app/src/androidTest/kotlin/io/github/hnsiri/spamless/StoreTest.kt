package io.github.hnsiri.spamless

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class StoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("spamless", Context.MODE_PRIVATE)
    private fun rule(p: String, action: Action = Action.BLOCK) = Rule(action, Field.BODY, p)

    @Before fun clear() {
        prefs.edit().clear().commit()
    }

    @Test fun activeRulesAreUserPlusTickedListsMinusDisabled() {
        val store = Store(context)
        store.userRules = listOf(rule("mine"), rule("slow one"))
        store.saveCommunity("en", listOf(rule("english"), rule("ok", Action.ALLOW)))
        store.saveCommunity("fa", listOf(rule("persian")))
        store.languages = setOf("en")
        store.disablePattern("slow one")
        assertEquals(listOf(rule("mine"), rule("english"), rule("ok", Action.ALLOW)), store.activeRules())
        store.languages = emptySet()
        assertEquals(listOf(rule("mine")), store.activeRules())
    }

    @Test fun unreadableListsReadAsEmpty() {
        prefs.edit().putString("user_rules", "<html>").putString("community_rules_en", "{\"rules\":[{}]}").commit()
        val store = Store(context)
        store.languages = setOf("en")
        assertEquals(emptyList<Rule>(), store.userRules)
        assertEquals(emptyList<Rule>(), store.communityRules("en"))
        assertEquals(emptyList<Rule>(), store.activeRules())
    }

    // The user's own allow rules may be in the unreadable list, so the readable block rules must not run alone.
    @Test fun anyUnreadableListTurnsFilteringOff() {
        val store = Store(context)
        store.saveCommunity("en", listOf(rule("english")))
        store.languages = setOf("en")
        prefs.edit().putString("user_rules", "<html>").commit()
        assertEquals(emptyList<Rule>(), store.activeRules())
        store.userRules = listOf(rule("mine"))
        prefs.edit().putString("community_rules_fa", "{").commit()
        assertEquals(listOf(rule("mine"), rule("english")), store.activeRules()) // fa isn't ticked
        store.languages = setOf("en", "fa")
        assertEquals(emptyList<Rule>(), store.activeRules())
    }

    @Test fun disabledPatternsAreWrittenToDisk() {
        val store = Store(context)
        store.disablePattern("a")
        store.disablePattern("b")
        assertEquals(setOf("a", "b"), store.disabledPatterns)
        // Read the file itself: the in-memory cache would show the set even if it was never written.
        val xml = File(context.dataDir, "shared_prefs/spamless.xml").readText()
        assertTrue(xml, xml.contains(">a<") && xml.contains(">b<"))
    }

    @Test fun languagesDefaultToPhoneLanguageOrEnglish() {
        val store = Store(context)
        val phone = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("fa"))
            assertEquals(setOf("fa"), store.languages)
            Locale.setDefault(Locale.GERMAN) // no German list
            assertEquals(setOf("en"), store.languages)
        } finally {
            Locale.setDefault(phone)
        }
        store.languages = emptySet()
        assertEquals(emptySet<String>(), store.languages)
    }

    @Test fun countAndUpdateDate() {
        val store = Store(context)
        assertEquals(0, store.blockedCount)
        assertEquals(0L, store.communityUpdatedAt("en"))
        store.incrementBlocked()
        store.incrementBlocked()
        assertEquals(2, store.blockedCount)
        store.resetBlocked()
        assertEquals(0, store.blockedCount)
        store.saveCommunity("en", listOf(rule("x")))
        assertTrue(store.communityUpdatedAt("en") > 0)
        assertEquals(Store.DEFAULT_BASE_URL, store.communityBaseUrl)
    }

    @Test fun markReadIsOffByDefault() = assertFalse(Store(context).markRead)

    // Shared by the listener and Test a message. Disabling an allow rule would block the messages it protects.
    @Test fun onlySlowBlockRulesAreDisabled() {
        val store = Store(context)
        store.onSlowRule(rule("slow allow", Action.ALLOW))
        store.onSlowRule(rule("slow block"))
        assertEquals(setOf("slow block"), store.disabledPatterns)
    }

    // Silent-failure review: otherwise a rule disabled once stays disabled even after delete and re-add.
    @Test fun deletingAUserRuleClearsItsDisabledMark() {
        val store = Store(context)
        store.userRules = listOf(rule("slow"), rule("kept"))
        store.disablePattern("slow")
        store.deleteUserRule(rule("slow"))
        assertEquals(listOf(rule("kept")), store.userRules)
        assertEquals(emptySet<String>(), store.disabledPatterns)
    }
}
