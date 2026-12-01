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
            val time = messageTime(sbn.notification)
            worker.execute { runCatching { filter(sbn.key, time, incoming) } }
        }
    }

    private fun filter(key: String, time: Long, incoming: Incoming) {
        // ponytail: rules re-read and compiled per notification; cache if profiling shows cost
        val rules = store.activeRules()
        fun spam(m: Incoming) = SafeFilter.check(rules, m.sender, m.body, store::onSlowRule) == Verdict.BLOCK
        if (!spam(incoming)) return
        // The key is per conversation: don't cancel a newer message (maybe a code) that replaced this one.
        val live = getActiveNotifications(arrayOf(key))?.firstOrNull() ?: return
        if (messageTime(live.notification) != time) return
        cancelNotification(key)
        // After the cancel, so a failed cancel leaves nothing marked. The action marks the whole conversation
        // read, so only if every message in it is spam: an earlier one may be a code. Errors are ignored.
        // ponytail: up to 10 messages, each checked within the budget; more are left unread.
        if (store.markRead) runCatching {
            val all = allMessages(live.notification)
            if (all.size <= 10 && all.all(::spam)) markAsReadAction(live.notification)?.send()
        }
        if (counted.add("$key@$time")) store.incrementBlocked()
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
