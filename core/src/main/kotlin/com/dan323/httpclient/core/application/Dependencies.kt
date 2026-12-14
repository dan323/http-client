package com.dan323.httpclient.core.application

import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.PartContent
import com.dan323.httpclient.core.domain.RequestTemplate

private val referencePattern = Regex("""\{\{\s*([^{}\s]+)\s*}}""")
private const val RESPONSE_MARKER = ".response."

/**
 * Names of the requests whose responses [this] reads: from the URL, header values, body, setting values,
 * assertions and the `>>` / `>>!` save path, and from the file variables those use (transitively). A reference `{{a.b.response.x}}` names
 * the request `a.b` (split on the first `.response.`, like `RequestSession`).
 */
// Over-inclusion note: a file variable is followed even where an earlier file variable or the environment shadows it
// inside another file value; that only adds a harmless extra prerequisite request.
private fun RequestTemplate.referencedNames(): Set<String> {
    val texts = ArrayDeque<String>()
    texts += url
    headers.forEach { texts += it.value }
    when (val b = body) {
        is Body.Text -> texts += b.content
        is Body.FromFile -> texts += b.path
        is Body.Form -> b.fields.forEach { texts += it.name; texts += it.value }
        is Body.Multipart -> b.parts.forEach { part ->
            part.headers.forEach { texts += it.value }
            texts += when (val c = part.content) { is PartContent.Text -> c.content; is PartContent.File -> c.path }
        }
        null -> {}
    }
    texts += settings.values
    texts += assertions
    saveResponse?.let { texts += it.path } // `>> {{other.response...}}.json` needs that request to run first
    val names = mutableSetOf<String>()
    val visited = mutableSetOf<String>()
    while (texts.isNotEmpty()) {
        for (m in referencePattern.findAll(texts.removeFirst())) {
            val ref = m.groupValues[1]
            val split = ref.indexOf(RESPONSE_MARKER)
            if (split > 0) names += ref.substring(0, split)
            else fileVariables[ref]?.let { if (visited.add(ref)) texts += it }
        }
    }
    return names
}

/**
 * Adds the named requests that [chosen] reads responses from (transitively), so a selected
 * request still works when it chains on earlier ones. Everything is returned in file order.
 */
fun withDependencies(all: List<RequestTemplate>, chosen: List<RequestTemplate>): List<RequestTemplate> {
    val needed = chosen.toMutableSet()
    val queue = ArrayDeque(chosen)
    while (queue.isNotEmpty()) {
        for (name in queue.removeFirst().referencedNames()) {
            all.filter { it.name == name }.forEach { if (needed.add(it)) queue.addLast(it) }
        }
    }
    return all.filter { it in needed }
}
