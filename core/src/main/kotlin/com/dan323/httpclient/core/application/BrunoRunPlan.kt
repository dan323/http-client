package com.dan323.httpclient.core.application

import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.PartContent
import com.dan323.httpclient.core.domain.RequestTemplate

/** One request of a Bruno collection run, named by its folder path ([name]) with the bare name in [shortName]. */
data class BrunoRunRequest(val name: String, val shortName: String, val request: BrunoRequest)

/**
 * What a run does with one request: [template] is sent unless [blocked] says why not. [unchecked] says which checks of
 * a sent request do not run, which fails it. [warnings] are for the user either way.
 */
data class BrunoStep(val template: RequestTemplate, val blocked: String?, val unchecked: String?, val warnings: List<String>)

/** Decides what of a Bruno collection is sent, given what could not be converted. Pure; nothing is sent here. */
object BrunoRunPlan {
    /**
     * [requests] in the order they run. Strict unless [allowPartial]: a request that would differ from Bruno's is not
     * sent, one whose checks cannot run is marked [BrunoStep.unchecked], and so is not sent a request using a variable
     * that a left-out block of an earlier one (or of itself, before sending) may have changed. [given] are the names the
     * user set (`--var`): they win over the collection and are never stale.
     */
    fun plan(requests: List<BrunoRunRequest>, allowPartial: Boolean, given: Set<String>): List<BrunoStep> {
        val stale = mutableSetOf<String>()
        var allStale = false
        return requests.map { r ->
            val losses = r.request.losses
            val template = r.request.template.let { it.copy(name = r.name, fileVariables = it.fileVariables - given) }
            // a pre-request script runs before its own request is sent, the other blocks after it
            val before = losses.sentDifferently.any { "script:pre-request" in it }
            if (before) { stale += losses.sets; allStale = allStale || losses.setsUnknown }
            val old = usedVariables(template).filter { it !in given && (allStale || it in stale) }
            stale += losses.sets
            allStale = allStale || losses.setsUnknown

            val warnings = r.request.warnings.toMutableList()
            val oldText = old.joinToString(", ") { "{{$it}}" }
            if (old.isNotEmpty() && allowPartial) warnings += "$oldText may be older than in Bruno: a block that is not converted can change it"
            val blocked = when {
                !r.request.converted -> r.request.warnings.lastOrNull() ?: "the request is not converted"
                allowPartial -> null
                losses.sentDifferently.isNotEmpty() ->
                    "not sent: ${losses.sentDifferently.distinct().joinToString("; ")} (--allow-partial sends it without)"
                old.isNotEmpty() ->
                    "not sent: a block that is not converted may have changed $oldText (pass --var, or --allow-partial to send the older value)"
                else -> null
            }
            val unchecked = if (allowPartial || blocked != null || losses.checksNotRun.isEmpty()) null
            else "checks not run: ${losses.checksNotRun.distinct().joinToString("; ")}"
            BrunoStep(template, blocked, unchecked, warnings)
        }
    }

    /** The variables [t] reads, through the values of its file variables too; dynamic variables are not variables. */
    private fun usedVariables(t: RequestTemplate): Set<String> {
        val texts = ArrayDeque<String>()
        texts += t.url
        t.headers.forEach { texts += it.value }
        when (val body = t.body) {
            is Body.Text -> texts += body.content
            is Body.FromFile -> texts += body.path
            is Body.Form -> body.fields.forEach { texts += it.name; texts += it.value }
            is Body.Multipart -> body.parts.forEach { part ->
                part.headers.forEach { texts += it.value }
                texts += when (val c = part.content) { is PartContent.Text -> c.content; is PartContent.File -> c.path }
            }
            null -> {}
        }
        texts += t.assertions
        val used = linkedSetOf<String>()
        while (texts.isNotEmpty()) {
            for (match in VariableResolver.pattern.findAll(texts.removeFirst())) {
                val name = VariableResolver.nameOf(match)
                if (!name.startsWith("$") && used.add(name)) t.fileVariables[name]?.let { texts += it }
            }
        }
        return used
    }
}
