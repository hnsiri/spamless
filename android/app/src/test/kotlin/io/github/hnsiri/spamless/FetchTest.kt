package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class FetchTest {
    @Test fun readCappedAcceptsLimit() = assertEquals(262_144, readCapped(ByteArrayInputStream(ByteArray(262_144))).size)
    @Test fun readCappedRejectsOverLimit() { assertThrows(IOException::class.java) { readCapped(ByteArrayInputStream(ByteArray(262_145))) } }
    // The message pins the check that runs before any network access (offline, a network error is an IOException too).
    @Test fun downloadRejectsHttp() = assertEquals("Only https:// URLs are allowed",
        assertThrows(IOException::class.java) { download("http://example.com/x.json") }.message)
}
