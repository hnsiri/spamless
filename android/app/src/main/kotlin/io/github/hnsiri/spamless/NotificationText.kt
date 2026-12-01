package io.github.hnsiri.spamless

import android.app.Notification
import android.app.Person
import android.os.Bundle

data class Incoming(val sender: String?, val body: String?, val fromContact: Boolean = false)

// Messaging apps put this URI on a saved contact's Person so that Do Not Disturb can recognise them.
private const val CONTACTS_URI = "content://com.android.contacts/"

/** The latest incoming message in [n], or null to skip it (a group summary, the user's own reply, or no text). */
@Suppress("DEPRECATION") // the typed getParcelable* overloads need API 33; minSdk is 28
fun extractIncoming(n: Notification): Incoming? {
    if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
    val extras = n.extras
    // After the trip to the listener this is a Parcelable[] whose items are Bundles.
    val last = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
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
