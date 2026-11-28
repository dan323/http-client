package com.dan323.httpclient.cli

import com.dan323.httpclient.mock.MockServer
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Fills the command-line transcripts of the user guide. A page marks one with
 *
 * ```
 * <!-- transcript: httpc assertions.http --env dev -->
 * ```...```
 * <!-- /transcript -->
 * ```
 *
 * and this replaces the code block between the markers with what `httpc` really prints (standard output and error,
 * in order) for that command, run in a copy of `samples/` against the mock server. The mock server listens on a free
 * port, given to the run as `--var base=...` and shown as the samples' `localhost:8080`; timings and dates are replaced
 * by fixed values, so a regeneration differs only when the output does. Runs only from `:cli:guideTranscripts`.
 */
class GuideTranscripts {
    private val pages = (System.getProperty("guide.pages") ?: error("Run through :cli:guideTranscripts")).split(java.io.File.pathSeparator).map(Path::of)
    private val samplesDir = Path.of(System.getProperty("guide.samples.dir") ?: error("Run through :cli:guideTranscripts"))

    @Test fun fillTranscripts() {
        val server = MockServer(0).start()
        try {
            var filled = 0
            for (page in pages) {
                val text = page.readText()
                val updated = MARKED.replace(text) { m ->
                    filled++
                    val command = m.groupValues[1].trim()
                    "<!-- transcript: $command -->\n```\n${transcript(command, server.port)}```\n<!-- /transcript -->"
                }
                if (updated != text) page.writeText(updated)
            }
            assertTrue(filled > 0, "No <!-- transcript: ... --> markers in $pages")
        } finally { server.stop() }
    }

    private fun transcript(command: String, port: Int): String {
        val words = command.split(Regex("\\s+"))
        require(words.first() == "httpc") { "A transcript command starts with httpc: $command" }
        val dir = samples()
        // --list sends nothing and refuses --var; every other command gets the mock server's address.
        val args = words.drop(1).map { if (it.endsWith(".http")) dir.resolve(it).toString() else it } +
            if ("--list" in words) emptyList() else listOf("--var", "base=http://localhost:$port")
        val bytes = ByteArrayOutputStream()
        // One stream for both, so the summary on the error stream lands where a terminal shows it.
        val stream = PrintStream(bytes, true, Charsets.UTF_8)
        val code = run(args, stream, stream)
        val output = normalize(bytes.toString(Charsets.UTF_8), dir, port)
        return "$ $command\n$output${if (output.endsWith("\n")) "" else "\n"}" + if (code != 0) "(exit code $code)\n" else ""
    }

    /**
     * Replaces what differs between runs: the mock server's port (shown as the samples' `localhost:8080`), the JDK's
     * exact version in the echoed `User-Agent` (shown as `21`), timings and dates. The first two are inside response
     * bodies, so each response's `content-length` changes by as many bytes as its body did, and stays true.
     */
    private fun normalize(text: String, dir: Path, port: Int): String = text
        .replace("\r\n", "\n")
        .replace(dir.toString() + java.io.File.separator, "")
        .split(Regex("(?m)^(?=### )")).joinToString("") { sameBodies(it, port) }
        .replace(Regex("""\b\d+ ms\b"""), "12 ms")
        .replace(Regex("""\bin \d+(\.\d+)?s\b"""), "in 0.1s")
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

    /** A fresh copy of `samples/` per command, so a command that writes files cannot change the next one's output. */
    private fun samples(): Path {
        val target = Files.createTempDirectory("httpc-guide").resolve("samples").createDirectories()
        Files.list(samplesDir).use { files ->
            files.filter { Files.isRegularFile(it) }.forEach { Files.copy(it, target.resolve(it.fileName)) }
        }
        return target
    }

    private companion object {
        val USER_AGENT = Regex("""Java-http-client/[0-9.]+""")
        const val USER_AGENT_SHOWN = "Java-http-client/21"
        val CONTENT_LENGTH = Regex("""(?im)^(content-length: )(\d+)$""")
        val MARKED = Regex("""<!-- transcript: (.+?) -->\n```[^\n]*\n.*?```\n<!-- /transcript -->""", RegexOption.DOT_MATCHES_ALL)
    }
}
