package io.github.hnsiri.spamless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class FetchTest {
    @Test fun readCappedAcceptsLimit() = assertEquals(262_144, readCapped(ByteArrayInputStream(ByteArray(262_144))).size)
    @Test fun readCappedRejectsOverLimit() { assertThrows(IOException::class.java) { readCapped(ByteArrayInputStream(ByteArray(262_145))) } }
    @Test fun downloadRejectsHttp() { assertThrows(IOException::class.java) { download("http://example.com/x.json") } }
}
