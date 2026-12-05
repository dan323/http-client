package com.dan323.httpclient.core.application

import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.Environment
import com.dan323.httpclient.core.domain.Header
import com.dan323.httpclient.core.domain.Part
import com.dan323.httpclient.core.domain.PartContent
import com.dan323.httpclient.core.domain.RequestTemplate

/**
 * A converted Bruno request. [warnings] name everything that could not be carried over (scripts, tests, other
 * authentication modes, ...): nothing is dropped silently.
 */
data class BrunoRequest(
    val template: RequestTemplate,
    val sequence: Int,
    val warnings: List<String>,
    /** False when the request cannot be written to a `.http` file at all; [warnings] says why. */
    val converted: Boolean = true,
)

/**
 * Settings from `collection.bru` or `folder.bru` that requests inherit: [headers], [auth] (set when [authSet], also
 * when the setting is "no authentication") and [variables] from `vars:pre-request`. [warnings] name what was not converted.
 */
data class BrunoSettings(
    val headers: List<Header> = emptyList(),
    val auth: Header? = null,
    val authSet: Boolean = false,
    val variables: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList(),
) {
    /** The settings seen by a request or sub-folder of this level: [child] wins over this by header name, auth and variable name. */
    fun then(child: BrunoSettings) = BrunoSettings(
        headers = headers.filter { h -> child.headers.none { it.name.equals(h.name, ignoreCase = true) } } + child.headers,
        auth = if (child.authSet) child.auth else auth,
        authSet = authSet || child.authSet,
        variables = variables + child.variables,
    )
}

/** An environment from `an environment file`; [secrets] are the names listed in `vars:secret` (Bruno keeps their values outside the file). */
data class BrunoEnvironment(val environment: Environment, val secrets: List<String>, val warnings: List<String> = emptyList())

/** Converts the text of Bruno `.bru` files into [RequestTemplate]s and [Environment]s. Pure text work, no I/O. */
object BrunoConverter {
    private val methods = setOf("get", "post", "put", "delete", "patch", "options", "head", "connect", "trace")
    private val processEnv = Regex("""\{\{\s*process\.env\.([A-Za-z0-9_.-]+)\s*}}""")
    private const val BOUNDARY = "BrunoBoundary"

    /** Blocks that carry nothing a request needs, so ignoring them is not worth a warning. */
    private val quiet = setOf("meta", "docs", "settings", "params:query", "params:path", "headers", "assert") +
        setOf("body:json", "body:text", "body:xml", "body:form-urlencoded", "body:multipart-form", "auth:basic", "auth:bearer")

    /**
     * [fallbackName] names a request without `meta { name }` (usually its file name without `.bru`).
     * [rootPrefix] is put before the relative file paths of multipart parts: Bruno resolves them from the collection
     * root, a `.http` file from its own folder, so a request converted into a subfolder needs `../` for each level.
     * [inherited] are the settings of the collection and the folders above: their headers are added unless the request
     * sets the same header, `auth: inherit` takes their authentication, their variables become file variables.
     */
    fun request(text: String, fallbackName: String, rootPrefix: String = "", inherited: BrunoSettings = BrunoSettings()): BrunoRequest {
        val file = BruParser.parse(text)
        val warnings = file.problems.map { "malformed block: $it" }.toMutableList()
        val methodBlock = file.blocks.firstOrNull { it.name in methods }
            ?: return notConverted(RequestTemplate(fallbackName, "GET", ""), 0, warnings, "no request block (get, post, ...) found")
        val meta = file.block("meta")?.entries().orEmpty()
        val name = meta.firstOrNull { it.key == "name" }?.value?.ifBlank { null } ?: fallbackName
        val sequence = meta.firstOrNull { it.key == "seq" }?.value?.toIntOrNull() ?: 0
        val type = meta.firstOrNull { it.key == "type" }?.value
        if (type != null && type != "http") warnings += "request type '$type' is not supported, treated as http"

        val settings = methodBlock.entries().associate { it.key to it.value }
        var url = fix(settings["url"].orEmpty())
        url = withParams(url, file, warnings)

        val own = file.block("headers")?.entries().orEmpty().filter { it.enabled }.singleLine("header", warnings).map { Header(it.key, fix(it.value)) }
        val headers = (inherited.headers.filter { h -> own.none { it.name.equals(h.name, ignoreCase = true) } } + own).toMutableList()
        val declared = headers.toList()
        val body = body(settings["body"], file, headers, warnings, rootPrefix).takeIf { readsBack(headers.filter(::fitsHeaderLine), it, warnings) }
        // a dropped body must not leave the Content-Type that was added for it
        if (body == null) { headers.clear(); headers.addAll(declared) }
        if (settings["auth"] == "inherit") {
            // a request that sets Authorization itself keeps it (as for every other header)
            if (headers.none { it.name.equals("Authorization", ignoreCase = true) }) inherited.auth?.let { headers += it }
        }
        else authHeader(settings["auth"], file, warnings)?.let { headers += it }
        val ownVariables = file.block("vars:pre-request")?.entries().orEmpty().filter { it.enabled }.singleLine("variable", warnings).associate { it.key to fix(it.value) }

        val assertions = assertions(file.block("assert"), warnings)
        reportOtherBlocks(file, warnings)
        val template = RequestTemplate(
            name = name.trim().replace(Regex("\\s+"), "-"),
            method = methodBlock.name.uppercase(),
            url = url,
            headers = writableHeaders(headers, warnings),
            body = body,
            fileVariables = referencesLast(writableVariables(inherited.variables + ownVariables, warnings)),
            assertions = writableAssertions(assertions, warnings),
        )
        // a request line needs a URL: without one the whole .http file would not parse
        val problem = when {
            settings["url"].isNullOrBlank() -> "there is no URL"
            !url.isOneLine() -> "the URL has a multi-line value"
            url.startsWith("HTTP/") -> "the URL reads as an HTTP version"
            else -> return BrunoRequest(template, sequence, warnings)
        }
        return notConverted(template.copy(url = ""), sequence, warnings, problem)
    }

    private fun notConverted(template: RequestTemplate, sequence: Int, warnings: List<String>, reason: String) =
        BrunoRequest(template, sequence, warnings + "$reason; the request is not converted", converted = false)

    private fun reportOtherBlocks(file: BruFile, warnings: MutableList<String>) {
        for (block in file.blocks) {
            if (block.name in quiet || block.name in methods || block.name == "vars:pre-request") continue
            warnings += when {
                block.name.startsWith("script:") || block.name == "tests" -> "block '${block.name}' (JavaScript) is not converted"
                block.name.startsWith("vars:") -> "block '${block.name}' is not converted (set the variables in the environment or as file variables)"
                block.name.startsWith("auth:") -> "authentication '${block.name}' is not converted"
                block.name.startsWith("body:") -> "body '${block.name}' is not converted"
                else -> "block '${block.name}' is not converted"
            }
        }
    }

    private fun writableHeaders(headers: List<Header>, warnings: MutableList<String>) = headers.filter { h ->
        fitsHeaderLine(h).also { if (!it) warnings += "header '${h.name.firstLine()}' cannot be written as one header line; it is not converted" }
    }

    private fun writableAssertions(assertions: List<String>, warnings: MutableList<String>) = assertions.filter { a ->
        a.isOneLine().also { if (!it) warnings += "assertion '${a.firstLine()}' has a multi-line value, which is not converted" }
    }

    /** Only a name without spaces or `=` makes an `@name = value` line; another one would be read as something else. */
    private fun writableVariables(variables: Map<String, String>, warnings: MutableList<String>) = variables.filterKeys { name ->
        (HttpLineSyntax.fileVariable("@$name = x")?.groupValues?.get(1) == name).also {
            if (!it) warnings += "variable '$name' has a name with spaces or '=', which a .http file cannot define; it is not converted"
        }
    }

    /**
     * Variables whose value refers to others go last: a reference to an *earlier* file variable beats the environment,
     * one to a *later* file variable does not, and Bruno resolves a reference with the final value (a folder or
     * request variable over the environment). Limit: a request-level variable that only some requests of a file define
     * is cumulative in a `.http` file, so it can still come after a reference-valued variable written for an earlier request.
     */
    private fun referencesLast(variables: Map<String, String>): Map<String, String> {
        val (refs, plain) = variables.entries.partition { "{{" in it.value }
        return LinkedHashMap<String, String>().apply { plain.forEach { put(it.key, it.value) }; refs.forEach { put(it.key, it.value) } }
    }

    /** Parses `collection.bru` or `folder.bru`: headers, the authentication mode and `vars:pre-request` are kept, the rest is reported. */
    fun settings(text: String): BrunoSettings {
        val file = BruParser.parse(text)
        val warnings = file.problems.map { "malformed block: $it" }.toMutableList()
        val mode = file.block("auth")?.entries().orEmpty().firstOrNull { it.key == "mode" }?.value
        val auth = if (mode == null || mode == "inherit") null else authHeader(mode, file, warnings)
        for (block in file.blocks) {
            if (block.name in setOf("meta", "docs", "headers", "auth", "auth:basic", "auth:bearer", "vars:pre-request")) continue
            warnings += "block '${block.name}' is not converted"
        }
        return BrunoSettings(
            headers = file.block("headers")?.entries().orEmpty().filter { it.enabled }.singleLine("header", warnings).map { Header(it.key, fix(it.value)) },
            auth = auth,
            authSet = mode != null && mode != "inherit",
            variables = file.block("vars:pre-request")?.entries().orEmpty().filter { it.enabled }.singleLine("variable", warnings).associate { it.key to fix(it.value) },
            warnings = warnings,
        )
    }

    /** Parses `environments/NAME.bru`: the `vars` block gives the variables, `vars:secret` the names whose values are not in the file. */
    fun environment(name: String, text: String): BrunoEnvironment {
        val file = BruParser.parse(text)
        val warnings = mutableListOf<String>()
        val vars = file.block("vars")?.entries().orEmpty().filter { it.enabled }.singleLine("variable", warnings).associate { it.key to fix(it.value) }
        val secrets = file.block("vars:secret")?.lines.orEmpty().map { it.trim().trimEnd(',').trim() }.filter { it.isNotEmpty() && !it.startsWith("~") }
        return BrunoEnvironment(Environment(name, vars), secrets, warnings)
    }

    /** A `.http` header, variable or form field is one line: entries with a multi-line value are left out, each with a warning. */
    private fun List<BruBlock.Entry>.singleLine(what: String, warnings: MutableList<String>): List<BruBlock.Entry> = filter {
        val ok = '\n' !in it.value
        if (!ok) warnings += "$what '${it.key}' has a multi-line value, which is not converted"
        ok
    }

    /** `{{process.env.X}}` becomes `{{$processEnv X}}` (which still needs `--allow-env X`); other `{{...}}` text is shared by both formats. */
    private fun fix(text: String) = processEnv.replace(text) { "{{\$processEnv ${it.groupValues[1]}}}" }

    /** Path params (`:id`) are substituted; enabled query params that the URL does not hold yet are appended. */
    private fun withParams(url: String, file: BruFile, warnings: MutableList<String>): String {
        var result = url
        for (p in file.block("params:path")?.entries().orEmpty().filter { it.enabled }.singleLine("path parameter", warnings)) {
            val marker = Regex("(?<=/):" + Regex.escape(p.key) + "(?=[/?#]|$)")
            if (marker.containsMatchIn(result)) result = marker.replace(result) { fix(p.value) }
            else warnings += "path parameter '${p.key}' does not occur in the URL"
        }
        val missing = file.block("params:query")?.entries().orEmpty().filter { it.enabled }.singleLine("query parameter", warnings)
            .filter { !queryHas(result, it.key) }
        if (missing.isNotEmpty()) {
            val extra = missing.joinToString("&") { "${it.key}=${fix(it.value)}" }
            result += (if ('?' in result) "&" else "?") + extra
        }
        return result
    }

    private fun queryHas(url: String, key: String) =
        url.substringAfter('?', "").substringBefore('#').split('&').any { it.substringBefore('=') == key }

    private fun body(kind: String?, file: BruFile, headers: MutableList<Header>, warnings: MutableList<String>, rootPrefix: String): Body? {
        fun ensureType(type: String) {
            if (headers.none { it.name.equals("Content-Type", ignoreCase = true) }) headers += Header("Content-Type", type)
        }
        return when (kind) {
            null, "none" -> null
            "json" -> text(file, "body:json", "application/json", ::ensureType, warnings)
            "text" -> text(file, "body:text", "text/plain", ::ensureType, warnings)
            "xml" -> text(file, "body:xml", "application/xml", ::ensureType, warnings)
            "formUrlEncoded" -> {
                val fields = file.block("body:form-urlencoded")?.entries().orEmpty().filter { it.enabled }.singleLine("form field", warnings)
                if (fields.isEmpty()) null else {
                    ensureType("application/x-www-form-urlencoded")
                    Body.Text(fields.joinToString("&") { "${it.key}=${fix(it.value)}" })
                }
            }
            "multipartForm" -> multipart(file, headers, warnings, rootPrefix)
            else -> { warnings += "body type '$kind' is not converted"; null }
        }
    }

    // Nothing from a collection may add a line to the `.http` file: such a line could be a directive that reads a local
    // file or writes the response over one.
    private fun String.isOneLine() = '\n' !in this && '\r' !in this

    private fun String.firstLine() = lineSequence().first()

    /** One line that is read as a header: `>> file: x` would be a response save, `# x: y` a comment, `&x: y` part of the URL. */
    private fun fitsHeaderLine(h: Header) = h.name.isOneLine() && h.value.isOneLine() &&
        h.name.none { it.isWhitespace() || it == '<' || it == '>' } && !HttpLineSyntax.isComment(h.name) && !HttpLineSyntax.isQueryContinuation(h.name)

    /**
     * True when the `.http` file gives [body] back as written and reads nothing else from it (no second request, file
     * reference, `>>` save or `<>` link). Otherwise the body is left out with a warning.
     */
    private fun readsBack(headers: List<Header>, body: Body?, warnings: MutableList<String>): Boolean {
        if (body == null) return true
        val written = HttpFileWriter.write(listOf(RequestTemplate(null, "POST", "http://host", headers, body)))
        val read = try {
            HttpFileParser().parse(written).requests.singleOrNull()
        } catch (_: HttpParseException) {
            null
        }
        val same = read != null && read.body == body && read.saveResponse == null && read.responseLinks.isEmpty()
        if (!same) warnings += "the body would not be read back from a .http file as written (a line such as ###, < path, >> path or <> path means something else there); the body is not converted"
        return same
    }

    private fun text(file: BruFile, block: String, type: String, ensureType: (String) -> Unit, warnings: MutableList<String>): Body? {
        val content = file.block(block)?.lines?.joinToString("\n")?.trimEnd()
        if (content.isNullOrEmpty()) { warnings += "body is declared but '$block' is empty or missing"; return null }
        ensureType(type)
        return Body.Text(fix(content))
    }

    private fun multipart(file: BruFile, headers: MutableList<Header>, warnings: MutableList<String>, rootPrefix: String): Body? {
        val fields = file.block("body:multipart-form")?.entries().orEmpty().filter { it.enabled }
        if (fields.isEmpty()) return null
        headers.removeAll { it.name.equals("Content-Type", ignoreCase = true) }
        headers += Header("Content-Type", "multipart/form-data; boundary=$BOUNDARY")
        val parts = fields.map { f ->
            val value = f.value.substringBefore(" @contentType(").trim()
            val file = Regex("""^@file\((.*)\)$""").find(value)?.groupValues?.get(1)
            if (file != null) {
                val paths = file.split('|')
                if (paths.size > 1) warnings += "multipart field '${f.key}' lists several files; only the first is kept"
                val given = paths.first().trim()
                val absolute = given.startsWith("/") || given.startsWith("\\") || Regex("^[A-Za-z]:").containsMatchIn(given)
                val path = if (absolute) given else rootPrefix + given
                if (!absolute) warnings += "multipart file '$given' is relative to the collection root; the files are not copied, so keep them at the same place relative to the converted requests.http (or pass --allow-file-root)"
                val shown = path.substringAfterLast('/').substringAfterLast('\\')
                Part(listOf(Header("Content-Disposition", "form-data; name=\"${f.key}\"; filename=\"$shown\"")), PartContent.File(path))
            } else {
                Part(listOf(Header("Content-Disposition", "form-data; name=\"${f.key}\"")), PartContent.Text(fix(value)))
            }
        }
        return Body.Multipart(BOUNDARY, parts)
    }

    private fun authHeader(mode: String?, file: BruFile, warnings: MutableList<String>): Header? = when (mode) {
        null, "none" -> null
        "basic" -> {
            val e = file.block("auth:basic")?.entries().orEmpty().associate { it.key to it.value }
            Header("Authorization", "Basic ${fix(e["username"].orEmpty())}:${fix(e["password"].orEmpty())}")
        }
        "bearer" -> {
            val token = file.block("auth:bearer")?.entries().orEmpty().firstOrNull { it.key == "token" }?.value.orEmpty()
            Header("Authorization", "Bearer ${fix(token)}")
        }
        else -> { warnings += "authentication '$mode' is not converted"; null }
    }

    private val operators = mapOf(
        "eq" to "==", "neq" to "!=", "gt" to ">", "gte" to ">=", "lt" to "<", "lte" to "<=",
        "contains" to "contains", "notContains" to "!contains", "startsWith" to "startsWith", "endsWith" to "endsWith",
        "matches" to "matches",
    )

    private fun assertions(block: BruBlock?, warnings: MutableList<String>): List<String> =
        block?.entries().orEmpty().filter { it.enabled }.mapNotNull { e ->
            val expression = when {
                e.key == "res.status" -> "status"
                e.key == "res.body" -> "body.*"
                e.key.startsWith("res.body.") -> "body.$." + e.key.removePrefix("res.body.")
                e.key.startsWith("res.body[") -> "body.$" + e.key.removePrefix("res.body")
                e.key.startsWith("res.headers.") -> "headers." + e.key.removePrefix("res.headers.")
                else -> { warnings += "assertion '${e.key}: ${e.value}' is not converted (unsupported expression)"; return@mapNotNull null }
            }
            val operator = e.value.substringBefore(' ')
            val expected = e.value.substringAfter(' ', "").trim()
            when {
                operator == "isDefined" -> "$expression exists"
                operator == "isUndefined" -> "$expression !exists"
                operator in operators && expected.isNotEmpty() -> "$expression ${operators.getValue(operator)} ${fix(expected)}"
                else -> { warnings += "assertion '${e.key}: ${e.value}' is not converted (unsupported operator '$operator')"; null }
            }
        }
}
