package com.dan323.httpclient.guide

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories

/** A fresh copy of the files of [samplesDir] in a temporary folder named `samples`, so the apps show the names a reader sees. */
internal fun copyOfSamples(samplesDir: Path): Path {
    val target = Files.createTempDirectory("httpc-guide").resolve("samples").createDirectories()
    Files.list(samplesDir).use { files ->
        files.filter { Files.isRegularFile(it) }.forEach { Files.copy(it, target.resolve(it.fileName)) }
    }
    return target
}
