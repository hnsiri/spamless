package io.github.hnsiri.spamless

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** A download failure whose message is written for the user (network errors from the system are not). */
class FetchException(message: String) : IOException(message)

/** Reads all of [input], failing as soon as it passes [max] bytes. (A loop: readNBytes needs API 33.) */
fun readCapped(input: InputStream, max: Int = Rules.MAX_BYTES): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = input.read(buf)
        if (n < 0) return out.toByteArray()
        out.write(buf, 0, n)
        if (out.size() > max) throw FetchException("List is larger than 256 KB")
    }
}

/** The text at [url], HTTPS only. The only network request the app makes, and only when the user taps Update. */
fun download(url: String): String {
    if (!url.startsWith("https://", ignoreCase = true)) throw FetchException("Only https:// URLs are allowed")
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true // HttpURLConnection never follows https → http
        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) throw FetchException("HTTP $code")
        return conn.inputStream.use { String(readCapped(it), Charsets.UTF_8) }
    } finally {
        conn.disconnect()
    }
}
