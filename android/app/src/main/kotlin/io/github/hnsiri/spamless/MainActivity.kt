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
import android.widget.Switch
import android.widget.TextView
import java.text.DateFormat
import java.util.Date

/** Home: status, the user's lists, the shared lists and the tools. */
class MainActivity : Activity() {
    private val store by lazy { Store(this) }

    private val access by lazy { findViewById<TextView>(R.id.access) }
    private val grantGroup by lazy { findViewById<View>(R.id.grantGroup) }
    private val watching by lazy { findViewById<TextView>(R.id.watching) }
    private val count by lazy { findViewById<TextView>(R.id.count) }
    private val blockCount by lazy { findViewById<TextView>(R.id.blockCount) }
    private val allowCount by lazy { findViewById<TextView>(R.id.allowCount) }
    private val listsOn by lazy { findViewById<TextView>(R.id.listsOn) }
    private val listsUpdated by lazy { findViewById<TextView>(R.id.listsUpdated) }
    private val markRead by lazy { findViewById<Switch>(R.id.markRead) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Some phones lack this screen; the hint below the button still says where to look.
        findViewById<View>(R.id.grant).setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        findViewById<View>(R.id.reset).setOnClickListener { store.resetBlocked() }
        markRead.setOnCheckedChangeListener { _, on -> store.markRead = on }
        findViewById<View>(R.id.blockList).setOnClickListener { openRules(Action.BLOCK) }
        findViewById<View>(R.id.allowList).setOnClickListener { openRules(Action.ALLOW) }
        findViewById<View>(R.id.lists).setOnClickListener { startActivity(Intent(this, ListsActivity::class.java)) }
        findViewById<View>(R.id.test).setOnClickListener { startActivity(Intent(this, TestActivity::class.java)) }
    }

    private fun openRules(action: Action) =
        startActivity(Intent(this, RulesActivity::class.java).putExtra(EXTRA_ACTION, action.name))

    // The listener counts while this screen is open, so the owner can watch it while texting.
    // Held here: prefs keep listeners weakly.
    private val onStoreChange = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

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
        access.setText(if (granted) R.string.on else R.string.off)
        grantGroup.visibility = if (granted) View.GONE else View.VISIBLE
        val sms = runCatching {
            val pkg = Telephony.Sms.getDefaultSmsPackage(this)!!
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
        watching.text = sms ?: getString(R.string.watching_none)
        count.text = "%d".format(store.blockedCount)
        val rules = store.userRules
        blockCount.text = "%d".format(rules.count { it.action == Action.BLOCK })
        allowCount.text = "%d".format(rules.count { it.action == Action.ALLOW })
        val langs = store.languages
        listsOn.text = if (langs.isEmpty()) getString(R.string.off)
            else resources.getQuantityString(R.plurals.lists_on, langs.size, langs.size)
        val at = langs.maxOfOrNull { store.communityUpdatedAt(it) } ?: 0L
        listsUpdated.text = when {
            langs.isEmpty() -> getString(R.string.lists_off)
            at == 0L -> getString(R.string.lists_never)
            else -> getString(R.string.lists_updated, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)))
        }
        markRead.isChecked = store.markRead
    }
}
