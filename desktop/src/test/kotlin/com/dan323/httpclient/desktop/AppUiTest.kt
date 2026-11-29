package com.dan323.httpclient.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.dan323.httpclient.core.application.AssertionResult
import com.dan323.httpclient.core.application.HttpFileParser
import com.dan323.httpclient.core.application.RunOutcome
import com.dan323.httpclient.core.domain.HttpResponse
import com.dan323.httpclient.mock.MockServer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Drives the real composables headlessly: open a file, pick an environment, click Send. */
@OptIn(ExperimentalTestApi::class)
class AppUiTest {
    private fun fixture(server: MockServer): AppState {
        val dir = Files.createTempDirectory("httpc-ui")
        Files.writeString(dir.resolve("http-client.env.json"), """{"dev":{"base":"http://127.0.0.1:${server.port}"}}""")
        val file = dir.resolve("t.http")
        Files.writeString(
            file,
            "# @name login\nPOST {{base}}/post\nContent-Type: application/json\n\n{\"token\":\"abc\"}\n\n###\n" +
                "# @name me\nGET {{base}}/bearer\nAuthorization: Bearer {{login.response.body.$.json.token}}\n",
        )
        return AppState().also { it.open(file) }
    }

    @Test fun helpOpensTheDesktopGuide() = runComposeUiTest {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        setContent { CompositionLocalProvider(LocalUriHandler provides handler) { AppRoot(AppState()) } }
        onNodeWithTag("help").performClick()
        assertEquals(listOf("https://dan323.github.io/http-client/desktop/"), opened)
        onNodeWithTag("help-fallback").assertDoesNotExist()
    }

    @Test fun helpShowsTheAddressWhenNoBrowserOpens() = runComposeUiTest {
        val handler = object : UriHandler { override fun openUri(uri: String) = throw IllegalStateException("no browser") }
        setContent { CompositionLocalProvider(LocalUriHandler provides handler) { AppRoot(AppState()) } }
        onNodeWithTag("help").performClick()
        onNodeWithText("Open https://dan323.github.io/http-client/desktop/ in a browser").assertExists()
    }

    @Test fun listsRequestsAndShowsFileName() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            setContent { AppRoot(state) }
            onNodeWithText("t.http").assertExists()
            onNodeWithText("login").assertExists()
            onNodeWithText("me").assertExists()
            onNodeWithText("Reset chain").assertExists()
            onNodeWithText("Forget responses").assertDoesNotExist()
        } finally { server.stop() }
    }

    @Test fun sendRunsChainAndShowsResponse() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            state.environment = "dev"
            setContent { AppRoot(state) }
            onNodeWithText("me").performClick()          // select the second request
            assertEquals(1, state.selected)
            onNodeWithText("Send").performClick()
            waitUntil(timeoutMillis = 10_000) { state.outcomes.size == 2 && !state.running }
            waitForIdle()
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("authenticated", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(listOf("login", "me"), state.outcomes.map { it.request.name })
        } finally { server.stop() }
    }

    @Test fun errorsAreShownInTheResponsePane() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)     // no environment selected -> {{base}} undefined
            setContent { AppRoot(state) }
            onNodeWithText("Send all").performClick()
            waitUntil(timeoutMillis = 10_000) { state.outcomes.isNotEmpty() && !state.running }
            waitForIdle()
            onAllNodes(hasText("Error: Undefined variable: base", substring = true)).assertCountEquals(2) // one per request (the problems list under the editor says "Line N: ...")
        } finally { server.stop() }
    }

    @Test fun environmentPickerListsEnvironments() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            setContent { AppRoot(state) }
            onNodeWithText("Environment: none").performClick()
            onNodeWithText("dev").performClick()
            assertEquals("dev", state.environment)
        } finally { server.stop() }
    }

    @Test fun ctrlEnterSendsAndCtrlSSaves() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            state.environment = "dev"
            setContent { AppRoot(state) }
            state.edit(state.text + "\n")
            assertEquals(true, state.dirty)
            onRoot().performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.S); keyUp(Key.CtrlLeft) }
            waitForIdle()
            assertEquals(false, state.dirty)
            onRoot().performKeyInput { keyDown(Key.CtrlLeft); pressKey(Key.Enter); keyUp(Key.CtrlLeft) }
            waitUntil(timeoutMillis = 10_000) { state.outcomes.isNotEmpty() && !state.running }
            assertEquals("login", state.outcomes.first().request.name)
        } finally { server.stop() }
    }

    private fun androidx.compose.ui.test.ComposeUiTest.sendAll(state: AppState) {
        state.environment = "dev"
        state.selected = 1
        onNodeWithText("Send").performClick()
        waitUntil(timeoutMillis = 10_000) { state.outcomes.size == 2 && !state.running }
        waitForIdle()
    }

    @Test fun headersTabAndStatusBadge() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            setContent { AppRoot(state) }
            sendAll(state)
            onAllNodesWithText("200 OK").assertCountEquals(2)       // one badge per response
            onAllNodesWithText("Headers (", substring = true)[0].performClick()
            onAllNodesWithText("content-type", substring = true)[0].assertExists()
        } finally { server.stop() }
    }

    @Test fun jsonNodesCollapseAndRawViewShowsOriginalText() = runComposeUiTest {
        val server = MockServer(0).start()
        try {
            val state = fixture(server)
            setContent { AppRoot(state) }
            sendAll(state)
            onAllNodesWithText("\"authenticated\"", substring = true).assertCountEquals(1)
            onAllNodesWithText("▾", substring = true)[0].performClick()    // collapse the root object of the first response
            waitForIdle()
            onAllNodesWithText("{…}", substring = true).assertCountEquals(1)
            onAllNodesWithText("Raw")[1].performClick()                    // second response -> raw text
            waitForIdle()
            onNodeWithText("\"authenticated\": true", substring = true).assertExists()
        } finally { server.stop() }
    }

    @Test fun cancelButtonIsEnabledOnlyWhileRunningAndShowsCancelled() = runComposeUiTest {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val http = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/slow") { ex ->
            entered.countDown()
            release.await(10, java.util.concurrent.TimeUnit.SECONDS)
            ex.sendResponseHeaders(200, -1); ex.close()
        }
        http.start()
        try {
            val dir = Files.createTempDirectory("httpc-ui-cancel")
            val file = dir.resolve("s.http")
            Files.writeString(file, "GET http://127.0.0.1:${http.address.port}/slow\n")
            val state = AppState().also { it.open(file) }
            setContent { AppRoot(state) }
            onNodeWithText("Cancel").assertIsNotEnabled()
            onNodeWithText("Send").performClick()
            waitUntil(timeoutMillis = 10_000) { state.running && entered.count == 0L }
            waitForIdle()
            onNodeWithText("Cancel").assertIsEnabled()
            onNodeWithText("Running…").assertIsNotEnabled()
            onNodeWithText("Cancel").performClick()
            waitUntil(timeoutMillis = 10_000) { state.cancelled && !state.running }
            waitForIdle()
            onNodeWithText("Cancelled").assertExists()
            onNodeWithText("Cancel").assertIsNotEnabled()
            onNodeWithText("Send").assertIsEnabled()
        } finally { release.countDown(); http.stop(0) }
    }

    @Test fun escapeCancelsARunningRequestAndShowsProgressMeanwhile() = runComposeUiTest {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val http = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/slow") { ex ->
            entered.countDown()
            release.await(10, java.util.concurrent.TimeUnit.SECONDS)
            ex.sendResponseHeaders(200, -1); ex.close()
        }
        http.start()
        try {
            val dir = Files.createTempDirectory("httpc-ui-esc")
            val file = dir.resolve("s.http")
            Files.writeString(file, "GET http://127.0.0.1:${http.address.port}/slow\n")
            val state = AppState().also { it.open(file) }
            setContent { AppRoot(state) }
            onNodeWithTag("run-progress").assertDoesNotExist()
            onRoot().performKeyInput { pressKey(Key.Escape) }   // nothing running: ignored
            waitForIdle()
            assertEquals(false, state.cancelled)
            onNodeWithText("Send").performClick()
            waitUntil(timeoutMillis = 10_000) { state.running && entered.count == 0L }
            waitForIdle()
            onNodeWithTag("run-progress").assertExists()
            onRoot().performKeyInput { pressKey(Key.Escape) }
            waitUntil(timeoutMillis = 10_000) { state.cancelled && !state.running }
            waitForIdle()
            onNodeWithText("Cancelled").assertExists()
            onNodeWithTag("run-progress").assertDoesNotExist()
        } finally { release.countDown(); http.stop(0) }
    }

    @Test fun resetChainShowsAChainResetNotice() = runComposeUiTest {
        val dir = Files.createTempDirectory("httpc-ui-reset")
        val file = dir.resolve("r.http")
        Files.writeString(file, "GET http://127.0.0.1:1/x\n")
        val state = AppState().also { it.open(file) }
        setContent { AppRoot(state) }
        onNodeWithText("Chain reset").assertDoesNotExist()
        onNodeWithText("Reset chain").performClick()
        waitForIdle()
        onNodeWithText("Chain reset").assertExists()
    }

    @Test fun aSecondResetRestartsTheNoticeTimer() = runComposeUiTest {
        val dir = Files.createTempDirectory("httpc-ui-reset2")
        val file = dir.resolve("r.http")
        Files.writeString(file, "GET http://127.0.0.1:1/x\n")
        val state = AppState().also { it.open(file) }
        setContent { AppRoot(state) }
        mainClock.autoAdvance = false
        onNodeWithText("Reset chain").performClick()
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Reset chain").performClick()
        mainClock.advanceTimeBy(2_000)   // 5 s after the first click, 2 s after the second
        onNodeWithText("Chain reset").assertExists()
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Chain reset").assertDoesNotExist()
    }

    @Test fun assertionResultsAreShownUnderTheResponse() = runComposeUiTest {
        val req = HttpFileParser().parse("# @assert status == 200\n# @assert body.id == 1\nGET http://h/a\n\n###\n# @assert status == 200\nGET http://h/b\n").requests
        val ok = RunOutcome.Success(
            req[0], HttpResponse(200, emptyList(), "{}".toByteArray(), 5),
            listOf(
                AssertionResult("status == 200", true, "200", "200", "ok"),
                AssertionResult("body.id == 1", false, "1", "2", "expected 1, got 2"),
            ),
        )
        val failed = RunOutcome.Failure(req[1], "connection refused", assertionsNotRun = 1)
        setContent { ResponsePane(listOf(ok, failed)) }
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("Assertions: 1 passed, 1 failed").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("PASS status == 200").assertExists()
        onNodeWithText("FAIL body.id == 1 -- expected 1, got 2").assertExists()
        onNodeWithText("1 assertion not run").assertExists()
    }
}
