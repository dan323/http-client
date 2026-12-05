package com.dan323.httpclient.intellij

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Path

/** Which paths are forgotten for the events the IDE really sends when files and folders go away. */
class ForgetOnPathChangeTest : BasePlatformTestCase() {
    private val forgotten = mutableListOf<Path>()

    private fun file(name: String): VirtualFile = myFixture.addFileToProject(name, "GET http://x/y\n").virtualFile

    private fun listen() = ApplicationManager.getApplication().messageBus.connect(testRootDisposable)
        .subscribe(VirtualFileManager.VFS_CHANGES, ForgetOnPathChange { forgotten.add(it) })

    private fun write(change: () -> Unit) = WriteCommandAction.runWriteCommandAction(project) { change() }

    private fun assertForgets(expected: VirtualFile, change: () -> Unit) {
        val old = Path.of(expected.path)
        forgotten.clear()
        write(change)
        assertEquals(listOf(old), forgotten)
    }

    fun testAFileThatIsRenamedMovedOrDeleted() {
        val renamed = file("renamed.http")
        val moved = file("moved.http")
        val deleted = file("deleted.http")
        val target = file("target/other.http").parent
        listen()
        assertForgets(renamed) { renamed.rename(this, "new.http") }
        assertForgets(moved) { moved.move(this, target) }
        assertForgets(deleted) { deleted.delete(this) }
    }

    fun testAFolderThatIsRenamedMovedOrDeleted() {
        val renamed = file("a/x.http").parent
        val moved = file("b/x.http").parent
        val deleted = file("c/x.http").parent
        val target = file("target/other.http").parent
        listen()
        assertForgets(renamed) { renamed.rename(this, "a2") }
        assertForgets(moved) { moved.move(this, target) }
        assertForgets(deleted) { deleted.delete(this) }
    }

    fun testAChangeOfContentForgetsNothing() {
        val edited = file("edited.http")
        listen()
        write { VfsUtil.saveText(edited, "GET http://x/z\n") }
        assertEquals(emptyList<Path>(), forgotten)
    }
}
