package com.dan323.httpclient.cli

import com.dan323.httpclient.core.domain.RequestTemplate
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MainTest {
    private val a = RequestTemplate("a", "GET", "http://x/a")
    private val b = RequestTemplate(null, "GET", "http://x/b")

    @Test fun parsesAllowEnv() {
        assertEquals(setOf("A", "B", "C"), parseArgs(listOf("f.http", "--allow-env", "A,B", "--allow-env", "C"))!!.allowEnv)
        assertEquals(emptySet(), parseArgs(listOf("f.http"))!!.allowEnv)
        assertNull(parseArgs(listOf("f.http", "--allow-env")))
    }

    @Test fun parsesOptions() {
        val o = parseArgs(listOf("f.http", "--env", "dev", "--request", "2", "--list"))
        assertEquals(Options(Path.of("f.http"), "dev", "2", true), o)
    }

    @Test fun parsesTimeout() {
        assertNull(parseArgs(listOf("f.http"))!!.timeoutMillis)
        assertEquals(30_000L, parseArgs(listOf("f.http", "--timeout", "30"))!!.timeoutMillis)
        assertEquals(500L, parseArgs(listOf("f.http", "--timeout", "500ms"))!!.timeoutMillis)
        assertEquals(120_000L, parseArgs(listOf("--timeout", "2m", "f.http"))!!.timeoutMillis)
    }

    @Test fun rejectsBadOrRepeatedOrMisplacedTimeout() {
        assertNull(parseArgs(listOf("f.http", "--timeout")))
        assertNull(parseArgs(listOf("f.http", "--timeout", "0")))
        assertNull(parseArgs(listOf("f.http", "--timeout", "soon")))
        assertNull(parseArgs(listOf("f.http", "--timeout", "1", "--timeout", "2")))
        assertNull(parseArgs(listOf("f.http", "--timeout", "1", "--list")))
    }

    @Test fun parsesAllowFileRoot() {
        assertEquals(emptyList(), parseArgs(listOf("f.http"))!!.allowFileRoots)
        val o = parseArgs(listOf("f.http", "--allow-file-root", "a", "--allow-file-root", "/b c"))!!
        assertEquals(listOf(Path.of("a"), Path.of("/b c")), o.allowFileRoots)
        assertNull(parseArgs(listOf("f.http", "--allow-file-root")))
        assertNull(parseArgs(listOf("f.http", "--allow-file-root", "")))
        assertNull(parseArgs(listOf("f.http", "--allow-file-root", "  ")))
        assertNull(parseArgs(listOf("f.http", "--allow-file-root", "/")))
    }

    @Test fun usageLinksToTheGuide() {
        for (args in listOf(listOf("--help"), emptyList(), listOf("f.http", "--nope"))) {
            val out = ByteArrayOutputStream()
            val err = ByteArrayOutputStream()
            assertEquals(2, run(args, PrintStream(out), PrintStream(err)), "$args")
            assertContains(err.toString(), "Guide: https://dan323.github.io/http-client/cli/")
            assertEquals("", out.toString(), "$args")
        }
    }

    @Test fun rejectsBadArgs() {
        assertNull(parseArgs(emptyList()))
        assertNull(parseArgs(listOf("f.http", "--env")))
        assertNull(parseArgs(listOf("f.http", "--nope")))
        assertNull(parseArgs(listOf("a.http", "b.http")))
    }

    @Test fun selectsByNameOrIndex() {
        assertEquals(listOf(a, b), select(listOf(a, b), null))
        assertEquals(listOf(a), select(listOf(a, b), "a"))
        assertEquals(listOf(b), select(listOf(a, b), "2"))
        assertNull(select(listOf(a, b), "3"))
    }

    @Test fun parsesFailOnHttpError() {
        assertEquals(false, parseArgs(listOf("f.http"))!!.failOnHttpError)
        assertEquals(true, parseArgs(listOf("f.http", "--fail-on-http-error"))!!.failOnHttpError)
        assertNull(parseArgs(listOf("f.http", "--fail-on-http-error", "--list")))
    }
}
