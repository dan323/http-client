package com.dan323.httpclient.guide

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories

/**
 * A fresh copy of the files of [samplesDir] in a temporary folder named `samples`, so the apps show the names a reader
 * sees. A local `http-client.private.env.json` (ignored by git, it holds your own values) is left out: it would override
 * the shared environment and put private values into the guide.
 */
internal fun copyOfSamples(samplesDir: Path): Path {
    val target = Files.createTempDirectory("httpc-guide").resolve("samples").createDirectories()
    Files.list(samplesDir).use { files ->
        files.filter { Files.isRegularFile(it) && it.fileName.toString() != PRIVATE_ENV }.forEach { Files.copy(it, target.resolve(it.fileName)) }
    }
    return target
}

private const val PRIVATE_ENV = "http-client.private.env.json"
