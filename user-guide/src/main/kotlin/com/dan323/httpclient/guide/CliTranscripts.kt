package com.dan323.httpclient.guide

import com.dan323.httpclient.mock.MockServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import com.dan323.httpclient.cli.run as httpc

/**
 * Fills the command-line transcripts of the user guide: `cliTranscripts SAMPLES_DIR PAGE...`. A page marks one with
 *
 * ```
 * <!-- transcript: httpc assertions.http --env dev -->
 * ```...```
 * <!-- /transcript -->
 * ```
 *
 * and this replaces the code block between the markers with what `httpc` really prints (standard output and error,
 * in order, and the exit code when it is not 0) for that command, run in a copy of `samples/` against the mock server.
 * Run by `:user-guide:cliTranscripts`. The output does not depend on the system, so a local run gives what CI expects.
 */
fun main(args: Array<String>) {
    require(args.size >= 2) { "Usage: cliTranscripts SAMPLES_DIR PAGE..." }
    val samplesDir = Path.of(args[0])
    val server = MockServer(0).start()
    try {
        var filled = 0
        for (page in args.drop(1).map(Path::of)) {
            val text = page.readText()
            val updated = MARKED.replace(text) { m ->
                filled++
                val command = m.groupValues[1].trim()
                // {% raw %}: Jekyll evaluates {{...}} even in code blocks, and transcripts show {{variables}} as written.
                "<!-- transcript: $command -->\n{% raw %}\n```\n${transcript(command, samplesDir, server.port)}```\n{% endraw %}\n<!-- /transcript -->"
            }
            if (updated != text) page.writeText(updated)
        }
        check(filled > 0) { "No <!-- transcript: ... --> markers in ${args.drop(1)}" }
        println("Filled $filled transcripts")
    } finally { server.stop() }
}

/** A sample's plain file name: no folder, so a command can only name a file of the samples copy. */
private val SAMPLE_FILE = Regex("""[A-Za-z0-9_-]+\.(http|rest)""")

/** Options a transcript may use, with whether each takes a value. None writes files, reads outside the samples or allows more. */
private val ALLOWED_OPTIONS = mapOf(
    "--env" to true, "--request" to true, "--var" to true, "--timeout" to true,
    "--list" to false, "--check" to false, "--quiet" to false, "--fail-on-http-error" to false,
)

/**
 * The commands come from the guide's pages, which any pull request can change, so only `httpc SAMPLE.http [OPTION...]`
 * with [ALLOWED_OPTIONS] is run: no `convert-bruno`, `--output`, `--report-*`, `--allow-*`, or path outside the samples.
 */
private fun checkAllowed(command: String, words: List<String>) {
    fun refuse(why: String): Nothing = throw IllegalArgumentException("Transcript command not allowed ($why): $command")
    if (words.firstOrNull() != "httpc") refuse("it must start with httpc")
    if (words.getOrNull(1)?.let(SAMPLE_FILE::matches) != true) refuse("the first argument must be a sample's file name, such as basic.http")
    var i = 2
    while (i < words.size) {
        val takesValue = ALLOWED_OPTIONS[words[i]] ?: refuse("'${words[i]}' is not one of ${ALLOWED_OPTIONS.keys}")
        if (takesValue && i + 1 >= words.size) refuse("'${words[i]}' needs a value")
        i += if (takesValue) 2 else 1
    }
}

private val MARKED = Regex("""<!-- transcript: (.+?) -->\n(?:\{% raw %}\n)?```[^\n]*\n.*?```\n(?:\{% endraw %}\n)?<!-- /transcript -->""", RegexOption.DOT_MATCHES_ALL)
private val USER_AGENT = Regex("""Java-http-client/[0-9.]+""")
private const val USER_AGENT_SHOWN = "Java-http-client/21"
private val CONTENT_LENGTH = Regex("""(?im)^(content-length: )(\d+)$""")

private fun transcript(command: String, samplesDir: Path, port: Int): String {
    val words = command.split(Regex("\\s+"))
    checkAllowed(command, words)
    // A fresh copy per command, so a command that writes files cannot change the next one's output.
    val dir = copyOfSamples(samplesDir)
    val args = words.drop(1).map { if (SAMPLE_FILE.matches(it)) dir.resolve(it).toString() else it }.withMockServer(words, port)
    val bytes = ByteArrayOutputStream()
    // One stream for both, so the summary on the error stream lands where a terminal shows it.
    val stream = PrintStream(bytes, true, Charsets.UTF_8)
    val code = httpc(args, stream, stream)
    val output = normalize(bytes.toString(Charsets.UTF_8), dir, port)
    return "$ $command\n$output${if (output.endsWith("\n")) "" else "\n"}" + if (code != 0) "(exit code $code)\n" else ""
}

/**
 * Points a command that sends requests at the mock server, as `--var base=http://localhost:PORT`. A `--var base=...` the
 * command already has gets the mock's address instead (a second one is a usage error). `--list` and `--check` send
 * nothing, so they get nothing: `--list` refuses `--var`, and with `--check` a `base` the command does not define would
 * hide the undefined-variable problems it reports.
 */
private fun List<String>.withMockServer(words: List<String>, port: Int): List<String> {
    if ("--list" in words || "--check" in words) return this
    val mock = "base=http://localhost:$port"
    val own = indices.firstOrNull { it > 0 && this[it - 1] == "--var" && this[it].startsWith("base=") }
    return if (own != null) toMutableList().also { it[own] = mock } else this + listOf("--var", mock)
}

/**
 * Replaces what differs between runs: the mock server's port (shown as the samples' `localhost:8080`), the JDK's
 * exact version in the echoed `User-Agent` (shown as `21`), timings and dates. The first two are inside response
 * bodies, so each response's `content-length` changes by as many bytes as its body did, and stays true.
 */
private fun normalize(text: String, dir: Path, port: Int): String = text
    .replace("\r\n", "\n")
    .replace(dir.toString() + File.separator, "")
    .split(Regex("(?m)^(?=### )")).joinToString("") { sameBodies(it, port) }
    // Timings only where httpc prints them: the status line `HTTP 200 (34 ms)` and the summary `... in 0.4s`, never in a body.
    .replace(Regex("""(?m)^(HTTP \d+[^\n]* \()\d+ ms\)$"""), "$112 ms)")
    .replace(Regex("""(?m)^(\d+ requests?, .* in )\d+(\.\d+)?s$"""), "$10.1s")
    .replace(Regex("""(?im)^(date: ).*$"""), "$1Sat, 28 Nov 2026 12:00:00 GMT")

private fun sameBodies(response: String, port: Int): String {
    fun fixed(s: String) = s.replace("localhost:$port", "localhost:8080").replace("127.0.0.1:$port", "localhost:8080")
        .replace(USER_AGENT, USER_AGENT_SHOWN)
    val split = response.indexOf("\n\n")
    if (split < 0) return fixed(response)
    val (head, body) = response.substring(0, split) to response.substring(split)
    val delta = fixed(body).toByteArray().size - body.toByteArray().size
    return fixed(head).replace(CONTENT_LENGTH) { "${it.groupValues[1]}${it.groupValues[2].toInt() + delta}" } + fixed(body)
}
