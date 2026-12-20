package com.dan323.httpclient.cli

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.jupiter.api.Assumptions.assumeTrue

class RunCollectionTest {
    private lateinit var server: HttpServer
    private val dir = Files.createTempDirectory("httpc-run")
    private val received = mutableListOf<String>()

    @BeforeTest fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            synchronized(received) {
                received += listOfNotNull(ex.requestURI.toString(), ex.requestHeaders.getFirst("Authorization"), ex.requestHeaders.getFirst("Cookie")).joinToString(" ")
            }
            ex.responseHeaders.add("Set-Cookie", "session=1; Path=/")
            ex.sendResponseHeaders(200, 2)
            ex.responseBody.use { it.write("ok".toByteArray()) }
        }
        server.start()
        write("bruno.json", "{}")
        write("environments/dev.bru", "vars {\n  host: http://127.0.0.1:${server.address.port}\n  api: {{host}}/api\n}\n")
        write("collection.bru", "vars:pre-request {\n  who: collection\n  host: http://unused.invalid\n}\n")
    }

    @AfterTest fun tearDown() {
        server.stop(0)
        dir.toFile().deleteRecursively()
    }

    private fun write(path: String, text: String): Path {
        val file = dir.resolve(path)
        Files.createDirectories(file.parent)
        return Files.writeString(file, text)
    }

    private fun request(path: String, name: String, seq: Int, url: String, extra: String = "") =
        write(path, "meta {\n  name: $name\n  seq: $seq\n}\n\nget {\n  url: $url\n  body: none\n  auth: none\n}\n\n$extra")

    private class Result(val code: Int, val out: String, val err: String)

    private fun cli(vararg args: String): Result {
        val o = ByteArrayOutputStream()
        val e = ByteArrayOutputStream()
        val code = run(listOf("run") + args, PrintStream(o), PrintStream(e))
        return Result(code, o.toString(), e.toString())
    }

    @Test fun runsFoldersFirstThenRequestsBySeqInOneSession() {
        request("last.bru", "Last", 2, "{{api}}/last")
        request("first.bru", "First", 1, "{{host}}/{{who}}")
        request("b-users/get.bru", "Get user", 1, "{{host}}/users")
        request("a-auth/login.bru", "Login", 1, "{{host}}/login")
        request("z-late/x.bru", "X", 1, "{{host}}/z")
        write("z-late/folder.bru", "meta {\n  name: z-late\n  seq: 1\n}\n")
        val r = cli(dir.toString(), "--env", "dev")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("/z", "/login session=1", "/users session=1", "/collection session=1", "/api/last session=1"), received)
        assertContains(r.out, "### b-users/Get user")
    }

    @Test fun aFolderInsideACollectionRunsOnlyThatFolderWithWhatItInherits() {
        request("root.bru", "Root", 1, "{{host}}/root")
        request("users/get.bru", "Get", 1, "{{host}}/{{who}}/{{level}}")
        write("users/folder.bru", "vars:pre-request {\n  level: folder\n}\n")
        val r = cli(dir.resolve("users").toString(), "--env", "dev")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("/collection/folder"), received)
    }

    @Test fun whatCannotBeRunFailsUnlessPartialIsAllowed() {
        request("1.bru", "Script", 1, "{{host}}/script", "script:pre-request {\n  req.setUrl('x')\n}\n")
        request("2.bru", "Checked", 2, "{{host}}/checked", "tests {\n  test('x', () => {})\n}\n")
        val json = dir.resolve("report.json")
        val strict = cli(dir.toString(), "--env", "dev", "--report-json", json.toString())
        assertEquals(1, strict.code)
        assertEquals(listOf("/checked"), received)
        assertContains(strict.err, "not sent")
        assertContains(strict.err, "checks not run")
        assertContains(strict.err, "2 requests, 0 passed, 2 failed")
        assertContains(Files.readString(json), "checks not run")

        received.clear()
        val partial = cli(dir.toString(), "--env", "dev", "--allow-partial")
        assertEquals(0, partial.code, partial.err)
        assertEquals(2, received.size)
        assertContains(partial.err, "warning: Script:")
    }

    @Test fun aValueAScriptWouldReplaceIsNotSentAndVarSuppliesIt() {
        write("environments/old.bru", "vars {\n  host: http://127.0.0.1:${server.address.port}\n  token: old\n}\n")
        request("1.bru", "Login", 1, "{{host}}/login", "vars:post-response {\n  token: res.body.token\n}\n")
        request("2.bru", "Me", 2, "{{host}}/me?t={{token}}")
        assertEquals(1, cli(dir.toString(), "--env", "old").code)
        assertEquals(listOf("/login"), received)
        received.clear()
        val given = cli(dir.toString(), "--env", "old", "--var", "token=new")
        assertEquals(0, given.code, given.err)
        assertEquals("/me?t=new session=1", received.last())
    }

    @Test fun listsAndSelectsByNameWithoutSending() {
        request("a/get.bru", "Get", 1, "{{host}}/a")
        request("b/get.bru", "Get", 1, "{{host}}/b")
        request("only.bru", "Only one", 1, "{{host}}/only")
        val list = cli(dir.toString(), "--list")
        assertContains(list.out, "1. a/Get  GET {{host}}/a")
        assertEquals(emptyList(), received)
        assertEquals(0, cli(dir.toString(), "--env", "dev", "--request", "b/Get").code)
        assertEquals(0, cli(dir.toString(), "--env", "dev", "--request", "Only one").code)
        assertEquals(listOf("/b", "/only"), received)
        assertEquals(1, cli(dir.toString(), "--env", "dev", "--request", "Get").code)
    }

    @Test fun problemsBeforeTheRunExit1AndStillReport() {
        val plain = Files.createDirectory(dir.resolve("environments/none-here"))
        val outside = Files.createTempDirectory("httpc-plain")
        try {
            val junit = dir.resolve("r.xml")
            val r = cli(outside.toString(), "--report-junit", junit.toString())
            assertEquals(1, r.code)
            assertContains(r.err, "not in a Bruno collection")
            assertContains(Files.readString(junit), "errors=\"1\"")
        } finally {
            outside.toFile().deleteRecursively()
            Files.delete(plain)
        }
        request("a.bru", "A", 1, "{{host}}/a")
        val unknown = cli(dir.toString(), "--env", "nope")
        assertContains(unknown.err, "Unknown environment: nope (available: dev)")
        assertEquals(1, unknown.code)
        assertEquals(1, cli(dir.resolve("missing").toString()).code)
        assertEquals(emptyList(), received)
    }

    @Test fun environmentValuesAreExpandedInAnyOrder() {
        write("environments/chain.bru", "vars {\n  deep: {{middle}}/c\n  middle: {{host}}/b\n  host: http://127.0.0.1:${server.address.port}\n}\n")
        request("a.bru", "A", 1, "{{deep}}")
        val r = cli(dir.toString(), "--env", "chain")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("/b/c"), received)
    }

    @Test fun aRequestThatTurnsRedirectsOffStaysOffThem() {
        server.createContext("/moved") { ex ->
            ex.responseHeaders.add("Location", "/target")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        request("a.bru", "A", 1, "{{host}}/moved", "settings {\n  followRedirects: false\n  timeout: 5000\n}\n")
        val r = cli(dir.toString(), "--env", "dev")
        assertEquals(0, r.code, r.err)
        assertContains(r.out, "HTTP 302")
        assertEquals(emptyList(), received)
    }

    @Test fun aHeaderTheClientSetsItselfStopsTheRequest() {
        request("a.bru", "A", 1, "{{host}}/a", "headers {\n  Host: virtual.example\n}\n")
        request("b.bru", "B", 2, "{{host}}/b", "headers {\n  Connection: keep-alive\n}\n")
        val r = cli(dir.toString(), "--env", "dev")
        assertContains(r.err, "header 'Host' is controlled by the HTTP client")
        assertEquals(listOf("/b"), received)
    }

    @Test fun aFailedSetupNeverWritesAReportOverACollectionFile() {
        val a = request("a.bru", "A", 1, "{{host}}/a")
        val before = Files.readString(a)
        assertEquals(2, cli(dir.resolve("missing").toString(), "--report-json", a.toString()).code)
        assertEquals(2, cli(dir.toString(), "--env", "nope", "--report-junit", dir.resolve("bruno.json").toString()).code)
        assertEquals(before, Files.readString(a))
    }

    @Test fun aReportPathThatLeavesALinkedFolderUpwardIsCheckedWhereTheWriterWillWrite() {
        val outside = Files.createTempDirectory("httpc-outside")
        try {
            Files.createDirectories(dir.resolve("sub"))
            val created = try { Files.createSymbolicLink(outside.resolve("ln"), dir.resolve("sub")); true } catch (_: Exception) { false }
            assumeTrue(created, "no symlink support/permission")
            val before = Files.readString(dir.resolve("bruno.json"))
            request("a.bru", "A", 1, "{{host}}/a")
            // text says outside/bruno.json; Linux and macOS go through the link to the collection's bruno.json, Windows
            // cuts `ln\..` down as text, so the report lands next to the link
            val r = cli(dir.toString(), "--env", "dev", "--report-json", "${outside.resolve("ln")}/../bruno.json")
            if (!System.getProperty("os.name").startsWith("Windows")) assertEquals(2, r.code, r.err)
            assertEquals(before, Files.readString(dir.resolve("bruno.json")))
        } finally {
            outside.toFile().deleteRecursively()
        }
    }

    @Test fun anEnvironmentThatCannotBeReadSaysWhy() {
        Files.write(dir.resolve("environments/bad.bru"), byteArrayOf(0xC3.toByte(), 0x28))
        request("a.bru", "A", 1, "{{host}}/a")
        val r = cli(dir.toString(), "--env", "bad")
        assertEquals(1, r.code)
        assertContains(r.err, "environments/bad.bru: larger than")
    }

    @Test fun aFullNameThatTwoRequestsShareSelectsNeither() {
        request("a/b.bru", "b", 1, "{{host}}/inner")
        request("root.bru", "a/b", 1, "{{host}}/outer")
        assertEquals(1, cli(dir.toString(), "--env", "dev", "--request", "a/b").code)
        assertEquals(0, cli(dir.toString(), "--env", "dev", "--request", "1").code)
        assertEquals(listOf("/inner"), received)
    }

    @Test fun formFieldsAreEncodedAfterTheirVariablesAreFilledIn() {
        val bodies = mutableListOf<String>()
        server.createContext("/form") { ex ->
            bodies += ex.requestHeaders.getFirst("Content-Type") + " " + ex.requestBody.readBytes().decodeToString()
            ex.sendResponseHeaders(204, -1)
            ex.close()
        }
        write("a.bru", "meta {\n  name: A\n}\n\npost {\n  url: {{host}}/form\n  body: formUrlEncoded\n  auth: none\n}\n\n" +
            "body:form-urlencoded {\n  q: x&y=z\n  p: {{password}}\n}\n")
        val r = cli(dir.toString(), "--env", "dev", "--var", "password=a+b c")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("application/x-www-form-urlencoded q=x%26y%3Dz&p=a%2Bb+c"), bodies)
    }

    @Test fun encodeUrlEncodesPathAndQueryAsBrunoDoes() {
        request("a.bru", "A", 1, "{{host}}/a%20b/{{part}}?q=a%20b&r=(1)", "settings {\n  encodeUrl: true\n}\n")
        request("b.bru", "B", 2, "{{host}}/c?q=a%20b", "settings {\n  encodeUrl: false\n}\n")
        val r = cli(dir.toString(), "--env", "dev", "--var", "part=x y")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("/a%20b/x%20y?q=a%2520b&r=(1)", "/c?q=a%20b session=1"), received)
    }

    @Test fun redirectsStopAtTheLimitWithTheRedirectAsTheAnswer() {
        server.createContext("/loop") { ex ->
            val n = ex.requestURI.path.substringAfterLast('/').toInt()
            synchronized(received) { received += "/loop/$n" }
            ex.responseHeaders.add("Location", "/loop/${n + 1}")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        request("a.bru", "A", 1, "{{host}}/loop/0", "settings {\n  maxRedirects: 1\n}\n")
        val one = cli(dir.toString(), "--env", "dev")
        assertEquals(0, one.code, one.err)
        assertContains(one.out, "HTTP 302")
        assertEquals(listOf("/loop/0", "/loop/1"), received)

        received.clear()
        request("a.bru", "A", 1, "{{host}}/loop/0")
        assertEquals(0, cli(dir.toString(), "--env", "dev").code)
        assertEquals(6, received.size)
    }

    @Test fun theSettingsBrunoWritesIntoANewRequestDoNotStopIt() {
        request("a.bru", "A", 1, "{{host}}/a", "settings {\n  encodeUrl: true\n  forwardAuthorizationHeader: false\n  timeout: 0\n}\n")
        val r = cli(dir.toString(), "--env", "dev")
        assertEquals(0, r.code, r.err)
        assertEquals(listOf("/a"), received)
    }

    @Test fun aHeaderThatWouldBeSentDifferentlyStopsTheRequest() {
        request("a.bru", "A", 1, "{{host}}/a", "headers {\n  {{who}}: value\n}\n")
        request("b.bru", "B", 2, "{{host}}/b", "headers {\n  Content-Length: 2\n}\n")
        request("c.bru", "C", 3, "{{host}}/c", "headers {\n  Content-Length: 0\n}\n")
        val r = cli(dir.toString(), "--env", "dev")
        assertContains(r.err, "header '{{who}}' has a variable in its name")
        assertContains(r.err, "header 'Content-Length' is controlled by the HTTP client")
        assertEquals(listOf("/c"), received)
    }

    @Test fun badUsageAndProtectedFiles() {
        val a = request("a.bru", "A", 1, "{{host}}/a")
        assertEquals(2, cli().code)
        assertEquals(2, cli(dir.toString(), "--check").code)
        assertEquals(2, cli(dir.toString(), "--env", "dev", "--output", a.toString()).code)
        assertFalse(Files.readString(a) == "ok")
        val answer = dir.resolve("answer.txt")
        assertEquals(0, cli(dir.toString(), "--env", "dev", "--output", answer.toString(), "--quiet").code)
        assertEquals("ok", Files.readString(answer))
    }
}
