package com.dan323.httpclient.intellij

import com.intellij.ide.BrowserUtil

/** The plugin page of the user guide, linked from the HTTP Response tool window and the environment header. */
internal const val GUIDE_URL = "https://dan323.github.io/http-client/plugin/"

/** Opens the guide in the browser; the platform reports a browser that cannot be started. */
internal fun openGuide() = BrowserUtil.browse(GUIDE_URL)
