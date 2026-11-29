package com.dan323.httpclient.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** The syntax and JSON palettes follow the Material theme, not the system's appearance. */
@OptIn(ExperimentalTestApi::class)
class ThemePaletteTest {
    @Test fun darkThemeIsDetectedFromTheColorScheme() = runComposeUiTest {
        var dark: Boolean? = null
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { dark = isDarkTheme() } }
        waitForIdle()
        assertEquals(true, dark)
    }

    @Test fun lightThemeIsDetectedFromTheColorScheme() = runComposeUiTest {
        var dark: Boolean? = null
        setContent { MaterialTheme(colorScheme = lightColorScheme()) { dark = isDarkTheme() } }
        waitForIdle()
        assertEquals(false, dark)
    }

    @Test fun appAndResponsesRenderInADarkTheme() = runComposeUiTest {
        val dir = Files.createTempDirectory("httpc-dark")
        val file = dir.resolve("t.http")
        Files.writeString(file, "# @name first\nGET http://localhost/{{x}}\n")
        val state = AppState().also { it.open(file) }
        try {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    AppRoot(state)
                    ResponsePane(emptyList())
                }
            }
            onNodeWithText("first").assertExists()
        } finally { state.close() }
    }
}
