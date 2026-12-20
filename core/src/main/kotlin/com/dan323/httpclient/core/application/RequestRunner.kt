package com.dan323.httpclient.core.application

import com.dan323.httpclient.core.domain.Body
import com.dan323.httpclient.core.domain.Header
import com.dan323.httpclient.core.domain.HttpRequest
import com.dan323.httpclient.core.domain.HttpResponse
import com.dan323.httpclient.core.domain.PartContent
import com.dan323.httpclient.core.domain.RequestOptions
import com.dan323.httpclient.core.domain.RequestTemplate
import com.dan323.httpclient.core.port.`in`.RunRequest
import com.dan323.httpclient.core.port.out.FileReader
import com.dan323.httpclient.core.port.out.HttpExecutor
import java.net.URLEncoder

class RequestRunner(
    private val executor: HttpExecutor,
    private val files: FileReader,
    private val dynamic: DynamicVariables,
    /** Total timeout for a request without `# @timeout`; null means none (the front ends pass [RequestTimeouts.DEFAULT_MILLIS]). */
    private val defaultTimeoutMillis: Long? = null,
    /** Upper limit for any request's total timeout, `# @timeout` included (set before redirects are followed, so it bounds the whole chain); null means no limit. */
    private val maxTimeoutMillis: Long? = null,
) : RunRequest {
    constructor(executor: HttpExecutor, files: FileReader) : this(executor, files, DynamicVariables())

    /** Substitutes variables in free text (e.g. an assertion) exactly as for request text. */
    fun resolveText(
        text: String,
        variables: Map<String, String>,
        extra: (String) -> String? = { null },
        fileVariables: Map<String, String> = emptyMap(),
        onSubstitute: (name: String, value: String) -> Unit = { _, _ -> },
    ): String = VariableResolver.resolve(text, variables, extra, dynamic, fileVariables, onSubstitute)

    override fun run(template: RequestTemplate, variables: Map<String, String>): HttpResponse =
        executor.execute(resolve(template, variables))

    /** [onSubstitute] is told each substituted `{{name}}` and its value (used to keep values out of failure messages). */
    fun resolve(
        t: RequestTemplate,
        env: Map<String, String>,
        extra: (String) -> String? = { null },
        onSubstitute: (name: String, value: String) -> Unit = { _, _ -> },
    ): HttpRequest =
        build(t, { onSubstitute("Authorization", it) }) { VariableResolver.resolve(it, env, extra, dynamic, t.fileVariables, onSubstitute) }

    /**
     * The bytes of a referenced file, sent unchanged. For `<@` ([variables]) a file holding `{{` is refused rather than
     * sent with its references unresolved. The message names the path as [written], never a substituted value.
     */
    private fun file(path: String, written: String, variables: Boolean): ByteArray {
        val bytes = files.read(path)
        if (variables && holdsReference(bytes)) throw UnsupportedFileVariablesException(written)
        return bytes
    }

    private fun holdsReference(bytes: ByteArray): Boolean {
        val brace = '{'.code.toByte()
        return (1 until bytes.size).any { bytes[it - 1] == brace && bytes[it] == brace }
    }

    private fun build(t: RequestTemplate, secret: (String) -> Unit, text: (String) -> String): HttpRequest = HttpRequest(
        method = t.method,
        url = text(t.url).let { if (t.encodeUrl) UrlEncoding.url(it) else it },
        headers = t.headers.map {
            val value = text(it.value)
            Header(it.name, if (it.name.trim().equals("Authorization", ignoreCase = true)) BasicAuth.encode(value, secret) else value)
        },
        body = when (val b = t.body) {
            null -> null
            is Body.Text -> text(b.content).toByteArray()
            is Body.Form -> b.fields.joinToString("&") {
                "${URLEncoder.encode(text(it.name), Charsets.UTF_8)}=${URLEncoder.encode(text(it.value), Charsets.UTF_8)}"
            }.toByteArray()
            is Body.FromFile -> file(text(b.path), b.path, b.variables)
            is Body.Multipart -> MultipartEncoder.encode(
                b.boundary,
                b.parts.map { part ->
                    EncodedPart(
                        part.headers.map { Header(it.name, text(it.value)) },
                        when (val c = part.content) {
                            is PartContent.Text -> text(c.content).toByteArray()
                            is PartContent.File -> file(text(c.path), c.path, c.variables)
                        },
                    )
                },
            )
        },
        options = options(t, text),
    )

    private fun options(t: RequestTemplate, text: (String) -> String): RequestOptions =
        RequestOptionsParser.parse(t.settings, defaultTimeoutMillis, text).let { o ->
            val max = maxTimeoutMillis
            val limited = o.copy(maxRedirects = t.maxRedirects)
            if (max == null) limited else limited.copy(timeoutMillis = o.timeoutMillis?.coerceAtMost(max) ?: max)
        }
}

/** A `<@ path` file holds `{{`: substituting variables inside files is not supported. */
class UnsupportedFileVariablesException(path: String) : RuntimeException(
    "'<@ $path': the file contains '{{' and variables inside files are not supported; use '< $path' to send it unchanged",
)
