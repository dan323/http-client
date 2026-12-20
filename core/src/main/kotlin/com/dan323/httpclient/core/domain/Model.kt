package com.dan323.httpclient.core.domain

data class Header(val name: String, val value: String)

sealed interface Body {
    data class Text(val content: String) : Body
    /**
     * Body loaded from a file, written `< ./path` in a .http file, or `<@ ./path` ([variables] true): the form that asks
     * for variables inside the file, which are not supported, so such a file is refused when it holds `{{`.
     */
    data class FromFile(val path: String, val variables: Boolean = false) : Body
    /** A `multipart/...` body split into [parts]; [boundary] is literal text from the `Content-Type` header. */
    data class Multipart(val boundary: String, val parts: List<Part>) : Body
    /**
     * The fields of an `application/x-www-form-urlencoded` body, each name and value encoded after its variables are
     * substituted. Only a request that is run without being written has one: a `.http` file holds the text as sent.
     */
    data class Form(val fields: List<FormField>) : Body
}

/** One field of a [Body.Form]; both may hold `{{variables}}`. */
data class FormField(val name: String, val value: String)

/** One part of a [Body.Multipart]: its own [headers] (including `Content-Disposition`) and its [content]. */
data class Part(val headers: List<Header>, val content: PartContent)

/** What a [Part] carries: text (may hold `{{variables}}`) or a file written `< ./path` or `<@ ./path`. */
sealed interface PartContent {
    data class Text(val content: String) : PartContent
    /** [variables] as in [Body.FromFile]. */
    data class File(val path: String, val variables: Boolean = false) : PartContent
}

/** A request as written in a .http file; may still contain `{{variables}}`. */
data class RequestTemplate(
    val name: String?,
    val method: String,
    val url: String,
    val headers: List<Header> = emptyList(),
    val body: Body? = null,
    /** 0-based line in the source where this request's block begins (after the preceding `###`). */
    val startLine: Int = 0,
    /** `# @setting [value]` directives other than `@name`, e.g. `timeout` to `5` or `no-redirect` to `""`. */
    val settings: Map<String, String> = emptyMap(),
    /** File variables (`@var = value`) defined at or before this request; they override environment values. */
    val fileVariables: Map<String, String> = emptyMap(),
    /** `# @assert <expr>` lines, in order, unparsed (see `AssertionEvaluator`). Kept apart from [settings]. */
    val assertions: List<String> = emptyList(),
    /** `>> path` / `>>! path` after the request: where to save the response body (path may hold `{{variables}}`). */
    val saveResponse: ResponseSave? = null,
    /** `<> path` lines after the request: the request keeps a link to its latest stored response (see `ResponseLinks`). */
    val responseLinks: List<String> = emptyList(),
    /** Encode the path and query after substituting variables, as Bruno's `encodeUrl` does. Not part of a `.http` file. */
    val encodeUrl: Boolean = false,
    /** Follow at most this many redirects and then answer with the redirect itself. Not part of a `.http` file. */
    val maxRedirects: Int? = null,
)

/** A `>> path` (never overwrites an existing file) or `>>! path` ([overwrite]) directive; [path] is relative to the .http file. */
data class ResponseSave(val path: String, val overwrite: Boolean)

/** A request with all variables substituted, ready to send. */
data class HttpRequest(
    val method: String,
    val url: String,
    val headers: List<Header> = emptyList(),
    val body: ByteArray? = null,
    val options: RequestOptions = RequestOptions(),
)

/** Per-request executor settings, resolved and validated from `# @setting` directives. */
data class RequestOptions(
    /** Maximum time for the whole exchange (headers and body). Null means no timeout. */
    val timeoutMillis: Long? = null,
    /** False disables following redirects (`@no-redirect`); true leaves the executor's own redirect policy. */
    val followRedirects: Boolean = true,
    /** HTTP proxy, or null for a direct connection. */
    val proxy: ProxyAddress? = null,
    /** False (`@no-cookie-jar`) means the session's cookie jar neither sends nor stores cookies for this request. */
    val useCookieJar: Boolean = true,
    /** As [RequestTemplate.maxRedirects]; null leaves only the follower's own limit, which fails the request. */
    val maxRedirects: Int? = null,
)

/** A validated HTTP proxy endpoint. */
data class ProxyAddress(val host: String, val port: Int) {
    init {
        require(host.isNotBlank()) { "Invalid @proxy value: empty host" }
        require(port in 1..65535) { "Invalid @proxy value: port $port out of range" }
    }

    override fun toString() = if (':' in host) "[$host]:$port" else "$host:$port"
}

data class HttpResponse(
    val statusCode: Int,
    val headers: List<Header>,
    val body: ByteArray,
    val durationMillis: Long,
) {
    fun header(name: String): String? = headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value

    /** All values of the header, case-insensitive name, in response order (repeated headers such as `Set-Cookie`). */
    fun headerValues(name: String): List<String> = headers.filter { it.name.equals(name, ignoreCase = true) }.map { it.value }

    /** The body decoded with the `charset` of the Content-Type header; UTF-8 when it is absent, malformed or unsupported. */
    fun bodyAsString(): String = body.toString(charset())

    private fun charset(): java.nio.charset.Charset {
        val type = header("Content-Type") ?: return Charsets.UTF_8
        val name = type.split(';').drop(1).map { it.trim() }
            .firstOrNull { it.startsWith("charset=", ignoreCase = true) }
            ?.substringAfter('=')?.trim()?.trim('"', '\'')
            ?: return Charsets.UTF_8
        return runCatching { java.nio.charset.Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }
}

/** [warnings] are non-fatal parse notes (e.g. ignored response handlers), each prefixed with its 1-based line. */
data class HttpFile(
    val requests: List<RequestTemplate>,
    val variables: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList(),
)

/** Named variable set, e.g. `dev` from http-client.env.json. */
data class Environment(val name: String, val variables: Map<String, String>)
