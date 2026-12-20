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
    private val escape = Regex("%[0-9A-Fa-f]{2}")

    fun component(text: String): String = URLEncoder.encode(text, Charsets.UTF_8)
        .replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")

    fun path(path: String): String = path.split('/').joinToString("/") { component(decode(it)) }

    /**
     * Every form [path] can take in an encoded URL when text next to it changes how its first or last segment is decoded:
     * a malformed escape there makes that segment go one escape at a time while the others stay as [path] has them (each
     * segment is decoded on its own, so the segments between are never affected).
     */
    fun pathForms(path: String): Set<String> {
        val parts = path.split('/')
        val ends = setOf(0, parts.lastIndex)
        val forms = LinkedHashSet<String>()
        for (first in listOf(false, true)) for (last in listOf(false, true)) {
            forms += parts.mapIndexed { i, part ->
                val each = (i == 0 && first) || (i == parts.lastIndex && last)
                component(if (each && i in ends) decodeEach(part) else decode(part))
            }.joinToString("/")
        }
        return forms
    }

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

    /**
     * As `decodeURIComponent`, and as Bruno does it: the whole text, else (when it is malformed) each `%XX` on its own,
     * so one that is not an ASCII character stays as it is.
     */
    fun decode(text: String): String = decodeWhole(text) ?: decodeEach(text)

    private fun decodeEach(text: String): String = escape.replace(text) {
        val byte = it.value.substring(1).toInt(16)
        if (byte < 0x80) byte.toChar().toString() else it.value
    }

    /** The query of an encoded URL holds [value] as this: split at `&`, a pair's name and value apart at its first `=`. */
    fun inQuery(value: String): String = value.split('&').mapIndexed { i, pair ->
        // the first piece continues a name and value that start before the value
        if (i == 0 || '=' !in pair) component(pair) else component(pair.substringBefore('=')) + "=" + component(pair.substringAfter('='))
    }.joinToString("&")

    /**
     * Every form [value] can take in a query: [inQuery], and, when its first piece holds a `=`, that piece with its name and
     * value apart, as it is when text before the value is the start of the name (`k{{v}}` with `ey=a b` is `key=a%20b`).
     */
    fun inQueryForms(value: String): Set<String> {
        val forms = linkedSetOf(inQuery(value))
        val pairs = value.split('&')
        if ('=' in pairs[0]) {
            val apart = { pair: String -> component(pair.substringBefore('=')) + "=" + component(pair.substringAfter('=')) }
            forms += (listOf(apart(pairs[0])) + pairs.drop(1).map { if ('=' in it) apart(it) else component(it) }).joinToString("&")
        }
        return forms
    }

    private fun decodeWhole(text: String): String? {
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            if (text[i] == '%') {
                if (!escape.matchesAt(text, i)) return null
                bytes.write(text.substring(i + 1, i + 3).toInt(16))
                i += 3
            } else {
                val end = if (text[i].isHighSurrogate() && i + 1 < text.length) i + 2 else i + 1
                bytes.write(text.substring(i, end).toByteArray())
                i = end
            }
        }
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }
}
