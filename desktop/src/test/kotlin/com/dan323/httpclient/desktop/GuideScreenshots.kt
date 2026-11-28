package com.dan323.httpclient.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.dan323.httpclient.core.domain.Header
import com.dan323.httpclient.core.domain.HttpRequest
import com.dan323.httpclient.core.domain.HttpResponse
import com.dan323.httpclient.core.port.out.HttpExecutor
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.test.Test

/**
 * Renders the desktop app for the user guide (`docs/guide/assets/desktop/`). Runs only from `:desktop:guideScreenshots`,
 * which sets `guide.screenshots.dir`; the plain `test` task excludes it. Everything that could change between runs is
 * fixed: the window size, the light theme, the sample files, and the responses (canned by [CannedHttpbin], with a fixed
 * duration), so a regeneration differs only when the UI does.
 */
@OptIn(ExperimentalTestApi::class)
class GuideScreenshots {
    private val outDir: Path = Path.of(System.getProperty("guide.screenshots.dir") ?: error("Run through :desktop:guideScreenshots"))

    private fun shot(name: String, scene: DesktopComposeUiTest.(AppState) -> Unit) =
        runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
            val state = AppState(runner = DesktopRunner(executor = CannedHttpbin)).also { it.open(samples().resolve("assertions.http")) }
            try {
                setContent { MaterialTheme(colorScheme = lightColorScheme()) { AppRoot(state) } }
                waitForIdle()
                scene(state)
                waitForIdle()
                outDir.createDirectories()
                ImageIO.write(captureToImage().toAwtImage(), "png", outDir.resolve("$name.png").toFile())
            } finally { state.close() }
        }

    @Test fun requestList() = shot("request-list") { state ->
        state.environment = "dev"
    }

    @Test fun environmentPicker() = shot("environment-picker") { state ->
        state.environment = "dev"
        waitForIdle()
        onNodeWithText("Environment: dev").performClick()
    }

    /** The sample's third request has one assertion that passes and one that fails. */
    @Test fun assertionResults() = shot("assertion-results") { state ->
        state.environment = "dev"
        onNodeWithText("expected-failure").performClick()
        onNodeWithText("Send").performClick()
        waitUntil(timeoutMillis = 10_000) { state.outcomes.isNotEmpty() && !state.running }
        // The pane builds its section off the UI thread: wait until it is drawn.
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("200 OK").fetchSemanticsNodes().isNotEmpty() }
    }

    /** A copy of `samples/` in a folder of the same name, so the app shows the paths a reader of the guide sees. */
    private fun samples(): Path {
        val target = Files.createTempDirectory("httpc-guide").resolve("samples").createDirectories()
        Files.list(Path.of(System.getProperty("guide.samples.dir") ?: "../samples")).use { files ->
            files.filter { Files.isRegularFile(it) }.forEach { Files.copy(it, target.resolve(it.fileName)) }
        }
        return target
    }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 800
    }
}

/** Answers like the mock server (httpbin-style JSON echo) but without a socket, a port or a clock. */
private object CannedHttpbin : HttpExecutor {
    override fun execute(request: HttpRequest): HttpResponse {
        val uri = URI(request.url)
        val args = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
            .joinToString(", ") { val (k, v) = (it.split('=', limit = 2) + "").take(2).let { p -> p[0] to p[1] }; "\"$k\": \"$v\"" }
        val json = request.body?.toString(Charsets.UTF_8)?.trim()?.takeIf { it.startsWith("{") } ?: "null"
        val body = """{
  "args": {$args},
  "json": $json,
  "method": "${request.method}",
  "url": "${request.url}"
}"""
        return HttpResponse(200, listOf(Header("Content-Type", "application/json")), body.toByteArray(), durationMillis = 12)
    }
}
