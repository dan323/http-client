package com.dan323.httpclient.intellij

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileDeleteEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import java.nio.file.Path

/**
 * Calls [forget] with the old path of every file or folder that is about to be deleted, moved or renamed. A folder gets
 * one event for itself, none for the files below it, so [forget] has to cover those too.
 */
internal class ForgetOnPathChange(private val forget: (Path) -> Unit) : BulkFileListener {
    override fun before(events: List<VFileEvent>) {
        for (e in events) {
            val leaves = e is VFileDeleteEvent || e is VFileMoveEvent ||
                // a rename is a change of the name property, not a move
                (e is VFilePropertyChangeEvent && e.propertyName == VirtualFile.PROP_NAME)
            if (!leaves) continue
            // a path of a non-local file system may not be a valid Path; nothing was run from it
            val path = e.file?.let { runCatching { Path.of(it.path) }.getOrNull() }
            if (path != null) forget(path)
        }
    }
}
