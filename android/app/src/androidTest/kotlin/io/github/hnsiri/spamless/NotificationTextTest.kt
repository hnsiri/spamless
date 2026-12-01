package io.github.hnsiri.spamless

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Intent
import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationTextTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun builder() = Notification.Builder(context, "test").setSmallIcon(android.R.drawable.sym_def_app_icon)
    private fun person(name: String, uri: String? = null) = Person.Builder().setName(name).setUri(uri).build()

    // A listener gets the notification through a Parcel, where EXTRA_MESSAGES comes back as Parcelable[].
    private fun parcel(n: Notification): Notification {
        val p = Parcel.obtain()
        try {
            n.writeToParcel(p, 0)
            p.setDataPosition(0)
            return Notification.CREATOR.createFromParcel(p)
        } finally {
            p.recycle()
        }
    }
    private fun extract(n: Notification) = extractIncoming(parcel(n))

    private fun lastFrom(sender: Person?) = builder().setStyle(
        Notification.MessagingStyle(person("Me"))
            .addMessage("hello", 1, person("Alice"))
            .addMessage("win a prize", 2, sender)
    ).build()

    @Test fun latestMessageWins() =
        assertEquals(Incoming("+15550001", "win a prize"), extract(lastFrom(person("+15550001"))))

    @Test fun ownReplySkipped() = assertNull(extract(lastFrom(null)))

    @Test fun bigTextFallback() = assertEquals(
        Incoming("BANK", "long text"),
        extract(builder().setContentTitle("BANK").setContentText("short")
            .setStyle(Notification.BigTextStyle().bigText("long text")).build()),
    )

    @Test fun plainTextFallback() = assertEquals(
        Incoming("BANK", "short"),
        extract(builder().setContentTitle("BANK").setContentText("short").build()),
    )

    @Test fun groupSummarySkipped() = assertNull(
        extract(builder().setContentTitle("BANK").setContentText("short").setGroup("g").setGroupSummary(true).build())
    )

    @Test fun contactDetected() {
        assertTrue(extract(lastFrom(person("Alice", "content://com.android.contacts/contacts/lookup/abc/1")))!!.fromContact)
        assertFalse(extract(lastFrom(person("+15550001", "tel:+15550001")))!!.fromContact)
        assertFalse(extract(lastFrom(person("+15550001")))!!.fromContact)
    }

    // Identifies the message across the SMS app's re-posts of the notification.
    @Test fun messageTimeIsTheLatestMessages() {
        assertEquals(2L, messageTime(parcel(lastFrom(person("+15550001")).apply { `when` = 99 })))
        assertEquals(42L, messageTime(parcel(builder().setWhen(42).setContentText("short").build())))
    }

    @Test fun nothingReadableSkipped() = assertNull(extract(builder().build()))

    private fun action(title: String, semantic: Int, pi: PendingIntent) =
        Notification.Action.Builder(null, title, pi).setSemanticAction(semantic).build()
    private fun intent(name: String) =
        PendingIntent.getBroadcast(context, name.hashCode(), Intent(name), PendingIntent.FLAG_IMMUTABLE)

    @Test fun findsMarkAsReadAmongActions() {
        val read = intent("spamless.test.read")
        val n = builder()
            .addAction(action("Reply", Notification.Action.SEMANTIC_ACTION_REPLY, intent("spamless.test.reply")))
            .addAction(action("Mark as read", Notification.Action.SEMANTIC_ACTION_MARK_AS_READ, read))
            .build()
        assertEquals(read, markAsReadAction(parcel(n)))
    }
    @Test fun noMarkAsReadActionIsNull() {
        val n = builder().addAction(action("Reply", Notification.Action.SEMANTIC_ACTION_REPLY, intent("spamless.test.reply"))).build()
        assertNull(markAsReadAction(parcel(n)))
    }
    // Silent-failure review: the action marks the whole conversation read, so an earlier unread message
    // (maybe a code) would lose its unread mark. Only a lone message is marked.
    @Test fun noMarkAsReadWithSeveralMessages() {
        val n = lastFrom(person("+15550001"))
            .apply { actions = arrayOf(action("Mark as read", Notification.Action.SEMANTIC_ACTION_MARK_AS_READ, intent("spamless.test.read"))) }
        assertNull(markAsReadAction(parcel(n)))
    }
}
