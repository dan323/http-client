package com.dan323.httpclient.core.application

import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * The URL encoding of Bruno's `encodeUrl` setting: every path segment and query name and value is encoded as
 * JavaScript's `encodeURIComponent` does. The query is encoded even where it already is (`%20` becomes `%2520`), a
 * path is not, and `#` is data, not the start of a fragment.
 */
internal object UrlEncoding {
    private val origin = Regex("^([a-z][a-z0-9+.-]*://[^/?#]*)(.*)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val escapes = Regex("(%[0-9A-Fa-f]{2})+")

    fun component(text: String): String = URLEncoder.encode(text, Charsets.UTF_8)
        .replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")

    fun path(path: String): String = path.split('/').joinToString("/") { component(decode(it)) }

    /** [url] with its path and query encoded; `http://` is put before a URL without a scheme. */
    fun url(url: String): String {
        val full = if (origin.matches(url)) url else "http://$url"
        val (start, rest) = origin.matchEntire(full)!!.destructured
        val query = rest.indexOf('?')
        if (query < 0) return start + path(rest)
        val pairs = rest.substring(query + 1).split('&').mapNotNull { pair ->
            val name = component(pair.substringBefore('='))
            if (name.isEmpty()) null else if ('=' in pair) "$name=${component(pair.substringAfter('='))}" else name
        }
        return start + path(rest.substring(0, query)) + "?" + pairs.joinToString("&")
    }

    /** `%XX` sequences as the text they stand for; one that is not UTF-8 stays as it is. */
    private fun decode(text: String): String = escapes.replace(text) { found ->
        val bytes = found.value.split('%').drop(1).map { it.toInt(16).toByte() }.toByteArray()
        try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            bytes.joinToString("") { if (it >= 0) it.toInt().toChar().toString() else "%%%02X".format(it.toInt() and 0xFF) }
        }
    }
}
