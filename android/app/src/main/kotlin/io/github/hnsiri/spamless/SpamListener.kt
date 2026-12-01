package io.github.hnsiri.spamless

import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.Executors

/** Dismisses the default SMS app's notifications for spam and counts them. Any error allows the message. */
class SpamListener : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val store by lazy { Store(this) }
    // The SMS app re-posts every open conversation when any SMS arrives; count each message once.
    private val counted = Recent() // worker thread only

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        runCatching {
            // Read every time: the user may switch SMS apps.
            if (sbn.packageName != Telephony.Sms.getDefaultSmsPackage(this)) return
            val incoming = extractIncoming(sbn.notification) ?: return
            if (incoming.fromContact) return // contacts are never filtered
            // `when` is the latest message's time, the same in every re-post of it.
            val id = "${sbn.key}@${sbn.notification.`when`}"
            worker.execute { runCatching { filter(sbn.key, id, incoming) } }
        }
    }

    private fun filter(key: String, id: String, incoming: Incoming) {
        // ponytail: rules re-read and compiled per notification; cache if profiling shows cost
        val verdict = SafeFilter.check(store.activeRules(), incoming.sender, incoming.body) { store.disablePattern(it.pattern) }
        if (verdict == Verdict.BLOCK) {
            cancelNotification(key)
            if (counted.add(id)) store.incrementBlocked()
        }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}

/** Remembers the last [max] ids. ponytail: in memory, so a re-post after the service restarts counts again. */
internal class Recent(private val max: Int = 50) {
    private val ids = ArrayDeque<String>()

    /** True the first time [id] is seen. */
    fun add(id: String): Boolean {
        if (id in ids) return false
        ids.addLast(id)
        if (ids.size > max) ids.removeFirst()
        return true
    }
}
