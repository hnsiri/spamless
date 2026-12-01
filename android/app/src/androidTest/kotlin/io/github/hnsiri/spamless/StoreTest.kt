package io.github.hnsiri.spamless

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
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

    @Test fun disabledPatternsAreWrittenToDisk() {
        val store = Store(context)
        store.disablePattern("a")
        store.disablePattern("b")
        assertEquals(setOf("a", "b"), store.disabledPatterns)
        // The returned set must be copied before adding, or the write is skipped; read the file itself.
        val xml = File(context.dataDir, "shared_prefs/spamless.xml").readText()
        assertTrue(xml, xml.contains(">a<") && xml.contains(">b<"))
    }

    @Test fun languagesDefaultToPhoneLanguageOrEnglish() {
        val store = Store(context)
        val phone = Locale.getDefault().language
        assertEquals(setOf(if (phone in Store.LANGUAGES) phone else "en"), store.languages)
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
}
