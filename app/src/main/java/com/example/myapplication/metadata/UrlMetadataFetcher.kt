package com.example.myapplication.metadata

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

sealed interface FetchResult {
    data class Ok(val meta: PageMetadata) : FetchResult
    data class Incomplete(val reason: String) : FetchResult // permanent: blocked, login, not HTML, 4xx
    data class Retry(val reason: String) : FetchResult // transient: network error, 429, 5xx
}

private const val MAX_BYTES = 512 * 1024
private const val MAX_REDIRECTS = 4

/** False for loopback, private, link-local, unique-local, multicast and unspecified addresses (SSRF guard). */
fun isPublicAddress(a: InetAddress): Boolean {
    if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return false
    if (a is Inet6Address && (a.address[0].toInt() and 0xFE) == 0xFC) return false // fc00::/7
    return true
}

/**
 * One best-effort GET per hop, no JavaScript, no media download, max 4 redirects, 512 KB body.
 * shortcut: the host is resolved and checked, then the connection resolves it again (DNS-rebinding window), pin the IP if this ever faces untrusted users.
 */
fun fetchMetadata(startUrl: String): FetchResult {
    var url = startUrl
    repeat(MAX_REDIRECTS + 1) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return FetchResult.Incomplete("bad url")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https" || uri.host.isNullOrEmpty()) return FetchResult.Incomplete("unsupported url")
        // cleartext is blocked on modern Android, so upgrade; plain string swap avoids URI re-encoding the path.
        val target = if (scheme == "http") "https:" + url.substring(5) else url
        val addrs = try { InetAddress.getAllByName(uri.host) } catch (e: IOException) { return FetchResult.Retry("dns") }
        if (addrs.any { !isPublicAddress(it) }) return FetchResult.Incomplete("blocked address")

        val c = URL(target).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 8_000; c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) LearningAssistant")
            c.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            val code = try { c.responseCode } catch (e: IOException) { return FetchResult.Retry("network") }
            when {
                code in 300..399 -> {
                    val loc = c.getHeaderField("Location") ?: return FetchResult.Incomplete("redirect without location")
                    url = runCatching { URI(target).resolve(loc).toString() }.getOrNull() ?: return FetchResult.Incomplete("bad redirect")
                }
                code == 429 || code >= 500 -> return FetchResult.Retry("http $code")
                code != 200 -> return FetchResult.Incomplete("http $code")
                else -> {
                    val type = c.contentType.orEmpty().lowercase()
                    if (!type.startsWith("text/html") && !type.startsWith("application/xhtml")) return FetchResult.Incomplete("not html")
                    val charset = Regex("charset=([\\w-]+)").find(type)?.groupValues?.get(1)?.let { runCatching { charset(it) }.getOrNull() } ?: Charsets.UTF_8
                    val html = try { readCapped(c) } catch (e: IOException) { return FetchResult.Retry("network") }.toString(charset)
                    val meta = parseHtmlMetadata(html, target)
                    return if (meta.isEmpty) FetchResult.Incomplete("no metadata") else FetchResult.Ok(meta)
                }
            }
        } finally { c.disconnect() }
    }
    return FetchResult.Incomplete("too many redirects")
}

private fun readCapped(c: HttpURLConnection): ByteArray {
    val out = ByteArrayOutputStream()
    c.inputStream.use { i ->
        val buf = ByteArray(16 * 1024); var n: Int
        while (i.read(buf).also { n = it } > 0 && out.size() < MAX_BYTES) out.write(buf, 0, n)
    }
    return out.toByteArray()
}
