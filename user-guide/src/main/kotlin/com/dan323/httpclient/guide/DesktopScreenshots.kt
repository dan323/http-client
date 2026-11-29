package com.dan323.httpclient.guide

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.dan323.httpclient.adapters.SessionFactory
import com.dan323.httpclient.core.domain.Header
import com.dan323.httpclient.core.domain.HttpRequest
import com.dan323.httpclient.core.domain.HttpResponse
import com.dan323.httpclient.core.port.out.HttpExecutor
import com.dan323.httpclient.desktop.AppRoot
import com.dan323.httpclient.desktop.AppState
import com.dan323.httpclient.desktop.DesktopRunner
import java.net.URI
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories

/**
 * Renders the desktop app for the user guide: `desktopScreenshots OUT_DIR SAMPLES_DIR` writes one PNG per scene
 * into OUT_DIR. Run by `:user-guide:desktopScreenshots`.
 *
 * Everything that could change between runs is fixed: the window size, the light theme, the sample file, and the
 * responses (canned by [CannedHttpbin], with a fixed duration), so a regeneration differs only when the UI does.
 * Fonts are the system's, so the images are only comparable between runs on the same system (CI uses Linux).
 */
@OptIn(ExperimentalTestApi::class)
fun main(args: Array<String>) {
    require(args.size == 2) { "Usage: desktopScreenshots OUT_DIR SAMPLES_DIR" }
    val (outDir, samplesDir) = args.map(Path::of)
    outDir.createDirectories()
    val scenes = DesktopScreenshots(outDir, samplesDir)
    scenes.requestList()
    scenes.environmentPicker()
    scenes.assertionResults()
}

@OptIn(ExperimentalTestApi::class)
private class DesktopScreenshots(private val outDir: Path, private val samplesDir: Path) {
    /** `samples/assertions.http` open, the request list beside the editor. */
    fun requestList() = shot("request-list") { state ->
        state.environment = "dev"
    }

    fun environmentPicker() = shot("environment-picker") { state ->
        state.environment = "dev"
        waitForIdle()
        onNodeWithText("Environment: dev").performClick()
    }

    /** The sample's third request has one assertion that passes and one that fails. */
    fun assertionResults() = shot("assertion-results") { state ->
        state.environment = "dev"
        onNodeWithText("expected-failure").performClick()
        onNodeWithText("Send").performClick()
        waitUntil(timeoutMillis = 10_000) { state.outcomes.isNotEmpty() && !state.running }
        // The pane builds its section off the UI thread: wait until it is drawn.
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithText("200 OK").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shot(name: String, scene: DesktopComposeUiTest.(AppState) -> Unit) =
        runDesktopComposeUiTest(width = WIDTH, height = HEIGHT) {
            val state = AppState(runner = DesktopRunner(factory = SessionFactory(CannedHttpbin)))
            try {
                state.open(copyOfSamples(samplesDir).resolve("assertions.http"))
                setContent { MaterialTheme(colorScheme = lightColorScheme()) { AppRoot(state) } }
                waitForIdle()
                scene(state)
                waitForIdle()
                ImageIO.write(captureToImage().toAwtImage(), "png", outDir.resolve("$name.png").toFile())
                println("Wrote ${outDir.resolve("$name.png")}")
            } finally { state.close() }
        }

    private companion object {
        const val WIDTH = 1280
        const val HEIGHT = 800
    }
}

/** Answers like the mock server (httpbin-style JSON echo), but without a socket, a port or a clock. */
private object CannedHttpbin : HttpExecutor {
    override fun execute(request: HttpRequest): HttpResponse {
        val uri = URI(request.url)
        val args = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.joinToString(", ") {
            val (key, value) = (it.split('=', limit = 2) + "").take(2)
            "\"$key\": \"$value\""
        }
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
