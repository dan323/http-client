package com.dan323.httpclient.adapters

import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrunoRunReaderTest {
    private val root = Files.createTempDirectory("httpc-bruno-run")

    @AfterTest fun cleanup() { root.toFile().deleteRecursively() }

    private fun file(path: String, text: String) {
        val f = root.resolve(path)
        Files.createDirectories(f.parent)
        Files.writeString(f, text)
    }

    private fun request(path: String, extra: String = "") =
        file(path, "meta {\n  name: ${path.substringAfterLast('/').removeSuffix(".bru")}\n  seq: 1\n}\n\nget {\n  url: http://h\n  body: none\n}\n\n$extra")

    private fun names(environment: String? = null) = BrunoRunReader.read(root, root, environment).requests.map { it.name }

    @Test fun foldersWithASeqArePutAtThatPositionAmongTheOthersByName() {
        file("bruno.json", "{}")
        for (folder in listOf("alpha", "Beta", "gamma", "delta")) request("$folder/r.bru")
        file("gamma/folder.bru", "meta {\n  name: gamma\n  seq: 1\n}\n")
        file("delta/folder.bru", "meta {\n  name: delta\n  seq: 3\n}\n")
        assertEquals(listOf("gamma/r", "alpha/r", "delta/r", "Beta/r"), names())
    }

    @Test fun foldersWithoutASeqAreInNameOrderWhateverTheCase() {
        file("bruno.json", "{}")
        for (folder in listOf("beta", "Alpha", "gamma")) request("$folder/r.bru")
        assertEquals(listOf("Alpha/r", "beta/r", "gamma/r"), names())
    }

    @Test fun aFileThatCannotBeReadIsARequestThatCannotBeSent() {
        file("bruno.json", "{}")
        Files.write(root.resolve("bad.bru"), byteArrayOf(0xC3.toByte(), 0x28))
        val request = BrunoRunReader.read(root, root, null).requests.single()
        assertEquals("bad", request.name)
        assertFalse(request.request.converted)
    }

    @Test fun duplicateNamesInAFolderStayApart() {
        file("bruno.json", "{}")
        for (f in listOf("a.bru", "b.bru")) file(f, "meta {\n  name: Same\n}\n\nget {\n  url: http://h\n}\n")
        assertEquals(listOf("Same", "Same-2"), names())
    }

    @Test fun aSecretIsNotFilledFromTheCollectionAndOnlyTheChosenEnvironmentIsReported() {
        file("bruno.json", "{}")
        file("collection.bru", "vars:pre-request {\n  token: from-collection\n  other: kept\n}\n")
        file("environments/dev.bru", "vars:secret [\n  token\n]\n")
        file("environments/prod.bru", "vars:secret [\n  key\n]\n")
        request("r.bru")
        val run = BrunoRunReader.read(root, root, "dev")
        assertEquals(mapOf("other" to "kept"), run.requests.single().request.template.fileVariables)
        assertEquals(listOf("environments/dev.bru: secret values are not in the collection; give token with --var"), run.warnings)
    }

    @Test fun theCollectionIsFoundFromAFolderInside() {
        file("bruno.json", "{}")
        request("a/b/r.bru")
        assertEquals(root.toAbsolutePath().normalize(), BrunoRunReader.collectionOf(root.resolve("a/b")))
        assertTrue(BrunoRunReader.read(root, root.resolve("a"), null).requests.single().name == "a/b/r")
        assertNull(BrunoRunReader.collectionOf(root.parent))
    }
}
