package com.dan323.httpclient.core.application

import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.Environment
import com.dan323.httpclient.core.domain.FormField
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
    /** False when the request cannot be converted at all; [warnings] says why. */
    val converted: Boolean = true,
    /** What a run of this request has to take into account, from its own file and from the settings it inherits. */
    val losses: BrunoLosses = BrunoLosses(),
    /** The name as written in Bruno (the template's name has its spaces replaced, as a `.http` file needs). */
    val name: String = template.name.orEmpty(),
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
    /** What is lost for every request below. */
    val losses: BrunoLosses = BrunoLosses(),
    /** Why the authentication of this level cannot be applied: it matters only to a request that inherits it. */
    val authLoss: List<String> = emptyList(),
) {
    /** The settings seen by a request or sub-folder of this level: [child] wins over this by header name, auth and variable name. */
    fun then(child: BrunoSettings) = BrunoSettings(
        headers = headers.filter { h -> child.headers.none { it.name.equals(h.name, ignoreCase = true) } } + child.headers,
        auth = if (child.authSet) child.auth else auth,
        authSet = authSet || child.authSet,
        variables = variables + child.variables,
        losses = losses + child.losses,
        authLoss = if (child.authSet) child.authLoss else authLoss,
    )
}

/**
 * An environment from `an environment file`; [secrets] are the names listed in `vars:secret` (Bruno keeps their values
 * outside the file) and [omitted] the variables whose value could not be converted.
 */
data class BrunoEnvironment(
    val environment: Environment,
    val secrets: List<String>,
    val warnings: List<String> = emptyList(),
    val omitted: List<String> = emptyList(),
)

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
     * With [forFile] false the request is converted to be run, not written: what only a `.http` file cannot hold
     * (a body it would read differently, a header name it would read as something else) is kept.
     */
    fun request(
        text: String,
        fallbackName: String,
        rootPrefix: String = "",
        inherited: BrunoSettings = BrunoSettings(),
        forFile: Boolean = true,
    ): BrunoRequest {
        val file = BruParser.parse(text)
        val warnings = file.problems.map { "malformed block: $it" }.toMutableList()
        val differently = warnings.toMutableList()
        /** Runs [convert] and counts what it warns about as sent differently, unless [harmless]. */
        fun <T> losing(harmless: (String) -> Boolean = { false }, convert: (MutableList<String>) -> T): T {
            val found = mutableListOf<String>()
            val result = convert(found)
            warnings += found
            differently += found.filterNot(harmless)
            return result
        }
        val methodBlock = file.blocks.firstOrNull { it.name in methods }
            ?: return notConverted(RequestTemplate(fallbackName, "GET", ""), 0, warnings, "no request block (get, post, ...) found", inherited.losses, fallbackName)
        val meta = file.block("meta")?.entries().orEmpty()
        val name = meta.firstOrNull { it.key == "name" }?.value?.ifBlank { null } ?: fallbackName
        val sequence = meta.firstOrNull { it.key == "seq" }?.value?.toIntOrNull() ?: 0
        val type = meta.firstOrNull { it.key == "type" }?.value
        if (type != null && type != "http") warnings += "request type '$type' is not supported, treated as http"

        val settings = methodBlock.entries().associate { it.key to it.value }
        var url = fix(settings["url"].orEmpty())
        url = losing({ "does not occur in the URL" in it }) { withParams(url, file, it) }

        val own = losing { found -> file.block("headers")?.entries().orEmpty().filter { it.enabled }.singleLine("header", found) }.map { Header(it.key, fix(it.value)) }
        val headers = (inherited.headers.filter { h -> own.none { it.name.equals(h.name, ignoreCase = true) } } + own).toMutableList()
        val declared = headers.toList()
        // an empty body and where a file is looked for do not change what is sent
        val converted = losing({ it.startsWith("body is declared but") || "relative to the collection root" in it }) {
            body(settings["body"], file, headers, it, if (forFile) rootPrefix else "", forFile)
        }
        // that warning is about the written file; a run reads the files from the collection itself
        if (!forFile) warnings.removeAll { "relative to the collection root" in it }
        val body = converted.takeIf { !forFile || readsBack(headers.filter(::fitsHeaderLine), it, warnings) }
        // a dropped body must not leave the Content-Type that was added for it
        if (body == null) { headers.clear(); headers.addAll(declared) }
        if (settings["auth"] == "inherit") {
            // a request that sets Authorization itself keeps it (as for every other header)
            if (headers.none { it.name.equals("Authorization", ignoreCase = true) }) inherited.auth?.let { headers += it }
        }
        else losing { authHeader(settings["auth"], file, it) }?.let { headers += it }
        if (settings["auth"] == "inherit" && headers.none { it.name.equals("Authorization", ignoreCase = true) }) differently += inherited.authLoss
        val ownVariables = losing { found -> file.block("vars:pre-request")?.entries().orEmpty().filter { it.enabled }.singleLine("variable", found) }
            .associate { it.key to fix(it.value) }

        val checks = mutableListOf<String>()
        val assertions = assertions(file.block("assert"), checks)
        warnings += checks
        val blocks = reportOtherBlocks(file, warnings)
        val sendable = if (forFile) writableHeaders(headers, warnings) else losing { sendableHeaders(headers, body, it) }
        val runSettings = if (forFile) emptyMap() else
            file.block("settings")?.entries().orEmpty().filter { it.enabled }.associate { it.key to it.value }
        val written = writableAssertions(assertions, checks)
        warnings += checks.filter { it !in warnings }
        val template = RequestTemplate(
            name = name.trim().replace(Regex("\\s+"), "-"),
            method = methodBlock.name.uppercase(),
            url = url,
            headers = sendable,
            settings = options(runSettings),
            body = body,
            fileVariables = referencesLast(writableVariables(inherited.variables + ownVariables, warnings)),
            assertions = written,
            encodeUrl = runSettings["encodeUrl"] == "true",
            // Bruno's own limit when none is set
            maxRedirects = if (forFile) null else runSettings["maxRedirects"]?.toIntOrNull()?.takeIf { it >= 0 } ?: 5,
        )
        val losses = inherited.losses + blocks + BrunoLosses(differently, checks)
        // a request line needs a URL: without one the whole .http file would not parse
        val problem = when {
            settings["url"].isNullOrBlank() -> "there is no URL"
            !url.isOneLine() -> "the URL has a multi-line value"
            forFile && url.startsWith("HTTP/") -> "the URL reads as an HTTP version"
            else -> return BrunoRequest(template, sequence, warnings, losses = losses, name = name.trim())
        }
        return notConverted(template.copy(url = ""), sequence, warnings, problem, losses, name.trim())
    }

    private fun notConverted(template: RequestTemplate, sequence: Int, warnings: List<String>, reason: String, losses: BrunoLosses, name: String) =
        BrunoRequest(template, sequence, warnings + "$reason; the request is not converted", converted = false, losses = losses, name = name)

    private fun isScript(block: BruBlock) = block.name.startsWith("script:") || block.name == "tests"

    /** What a left-out script, `tests` or `vars:post-response` block means for a run. */
    private fun blockLosses(block: BruBlock, message: String): BrunoLosses = when {
        block.name == "script:pre-request" -> BrunoLosses.ofScript(block.text()) + BrunoLosses(sentDifferently = listOf(message))
        isScript(block) -> BrunoLosses.ofScript(block.text()) + BrunoLosses(checksNotRun = listOf(message))
        block.name == "vars:post-response" ->
            BrunoLosses(sets = block.entries().filter { it.enabled }.map { it.key.removePrefix("@") }.toSet())
        else -> BrunoLosses()
    }

    private fun reportOtherBlocks(file: BruFile, warnings: MutableList<String>): BrunoLosses {
        var losses = BrunoLosses()
        for (block in file.blocks) {
            if (block.name in quiet || block.name in methods || block.name == "vars:pre-request") continue
            warnings += when {
                block.name.startsWith("script:") || block.name == "tests" -> "block '${block.name}' (JavaScript) is not converted"
                block.name.startsWith("vars:") -> "block '${block.name}' is not converted (set the variables in the environment or as file variables)"
                block.name.startsWith("auth:") -> "authentication '${block.name}' is not converted"
                block.name.startsWith("body:") -> "body '${block.name}' is not converted"
                else -> "block '${block.name}' is not converted"
            }
            losses += blockLosses(block, warnings.last())
        }
        return losses
    }

    /** Headers that can be sent as Bruno sends them; a `.http` file is not involved. */
    private fun sendableHeaders(headers: List<Header>, body: Body?, warnings: MutableList<String>) = headers.filter { h ->
        when {
            !h.name.isOneLine() || !h.value.isOneLine() -> {
                warnings += "header '${h.name.firstLine()}' holds a line break; it is not sent"
                false
            }
            "{{" in h.name -> {
                warnings += "header '${h.name}' has a variable in its name, which is not expanded; it is not sent"
                false
            }
            else -> {
                if (changesWhenDropped(h, body)) warnings += HttpLineSyntax.clientControlledHeaderMessage(h.name)
                true
            }
        }
    }

    /** A header the client sets itself changes nothing when it says what the client does anyway. */
    private fun changesWhenDropped(h: Header, body: Body?) = HttpLineSyntax.isClientControlledHeader(h.name) && when (h.name.trim().lowercase()) {
        "content-length" -> h.value.trim().toIntOrNull().let { it == null || it != knownLength(body) }
        "connection" -> !h.value.trim().equals("keep-alive", ignoreCase = true)
        else -> true
    }

    /** The bytes [body] will have, when that is known before variables and files are read. */
    private fun knownLength(body: Body?): Int? = when {
        body == null -> 0
        body is Body.Text && "{{" !in body.content -> body.content.toByteArray().size
        else -> null
    }

    /** The redirect and timeout settings as `.http` settings (timeout in milliseconds, 0 and `inherit` mean none). */
    private fun options(given: Map<String, String>): Map<String, String> = buildMap {
        if (given["followRedirects"] == "false" || given["maxRedirects"] == "0") put("no-redirect", "true")
        given["timeout"]?.toLongOrNull()?.takeIf { it > 0 }?.let { put("timeout", "${it}ms") }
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
        var losses = BrunoLosses(sentDifferently = warnings.toList())
        val mode = file.block("auth")?.entries().orEmpty().firstOrNull { it.key == "mode" }?.value
        val authLoss = mutableListOf<String>()
        val auth = if (mode == null || mode == "inherit") null else authHeader(mode, file, authLoss)
        warnings += authLoss
        for (block in file.blocks) {
            if (block.name in setOf("meta", "docs", "headers", "auth", "auth:basic", "auth:bearer", "vars:pre-request")) continue
            val message = "block '${block.name}' is not converted"
            warnings += message
            losses += if (block.name == "assert") BrunoLosses(checksNotRun = listOf(message)) else blockLosses(block, message)
        }
        val dropped = mutableListOf<String>()
        val headers = file.block("headers")?.entries().orEmpty().filter { it.enabled }.singleLine("header", dropped).map { Header(it.key, fix(it.value)) }
        val variables = file.block("vars:pre-request")?.entries().orEmpty().filter { it.enabled }.singleLine("variable", dropped).associate { it.key to fix(it.value) }
        warnings += dropped
        return BrunoSettings(
            headers = headers,
            auth = auth,
            authSet = mode != null && mode != "inherit",
            variables = variables,
            warnings = warnings,
            losses = losses + BrunoLosses(sentDifferently = dropped),
            authLoss = authLoss,
        )
    }

    /** The `seq` in the `meta` block of a `folder.bru`, or null. */
    fun folderSequence(text: String): Int? =
        BruParser.parse(text).block("meta")?.entries().orEmpty().firstOrNull { it.key == "seq" }?.value?.toIntOrNull()

    /** Parses `environments/NAME.bru`: the `vars` block gives the variables, `vars:secret` the names whose values are not in the file. */
    fun environment(name: String, text: String): BrunoEnvironment {
        val file = BruParser.parse(text)
        val warnings = mutableListOf<String>()
        val all = file.block("vars")?.entries().orEmpty().filter { it.enabled }
        val vars = all.singleLine("variable", warnings).associate { it.key to fix(it.value) }
        val secrets = file.block("vars:secret")?.lines.orEmpty().map { it.trim().trimEnd(',').trim() }.filter { it.isNotEmpty() && !it.startsWith("~") }
        return BrunoEnvironment(Environment(name, vars), secrets, warnings, all.map { it.key }.filter { it !in vars })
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

    private fun body(
        kind: String?,
        file: BruFile,
        headers: MutableList<Header>,
        warnings: MutableList<String>,
        rootPrefix: String,
        forFile: Boolean,
    ): Body? {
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
                    // a run encodes the fields once their variables are known; a .http file sends its text as written
                    if (forFile) Body.Text(fields.joinToString("&") { "${fix(it.key)}=${fix(it.value)}" })
                    else Body.Form(fields.map { FormField(fix(it.key), fix(it.value)) })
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
