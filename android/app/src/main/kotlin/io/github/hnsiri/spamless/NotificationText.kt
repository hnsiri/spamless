package io.github.hnsiri.spamless

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.os.Bundle

data class Incoming(val sender: String?, val body: String?, val fromContact: Boolean = false)

// Messaging apps put this URI on a saved contact's Person so that Do Not Disturb can recognise them.
private const val CONTACTS_URI = "content://com.android.contacts/"

// The typed getParcelable* overloads need API 33; minSdk is 28.
// After the trip to the listener EXTRA_MESSAGES is a Parcelable[] whose items are Bundles.
@Suppress("DEPRECATION")
private fun lastMessage(n: Notification) = n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle

/** The latest incoming message in [n], or null to skip it (a group summary, the user's own reply, or no text). */
@Suppress("DEPRECATION")
fun extractIncoming(n: Notification): Incoming? {
    if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
    val extras = n.extras
    val last = lastMessage(n)
    if (last != null) {
        val person = last.getParcelable<Person>("sender_person")
        // No sender means the user wrote it (an inline reply).
        val sender = (person?.name ?: last.getCharSequence("sender"))?.toString() ?: return null
        val fromContact = person?.uri?.startsWith(CONTACTS_URI) == true
        return Incoming(sender, last.getCharSequence("text")?.toString(), fromContact)
    }
    val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
    return if (sender == null && body == null) null else Incoming(sender, body)
}

/** The latest message's own time, or the notification's; it stays the same when the SMS app re-posts it. */
fun messageTime(n: Notification): Long = lastMessage(n)?.getLong("time") ?: n.`when`

/**
 * The SMS app's own "mark as read" action on [n], or null if it has none. Also null when [n] holds several
 * messages: the action marks the whole conversation read, and an earlier unread one may be a code.
 */
@Suppress("DEPRECATION")
fun markAsReadAction(n: Notification): PendingIntent? =
    if ((n.extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.size ?: 0) > 1) null
    else n.actions?.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }?.actionIntent
