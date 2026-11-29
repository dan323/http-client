package com.dan323.httpclient.intellij

import com.dan323.httpclient.viewmodel.EnvironmentPickerModel
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import java.nio.file.Path
import java.util.function.Function
import javax.swing.DefaultComboBoxModel
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.event.PopupMenuEvent
import javax.swing.event.PopupMenuListener

/**
 * Puts the environment picker in the header of every `.http` editor, like JetBrains' HTTP Client. The choice lives in
 * [HttpClientService] (per project, until the IDE restarts), so picking it in one file applies to runs from all files
 * and every open header follows it. All logic is in `view-model` ([EnvironmentPickerModel], unit
 * tested); this file is Swing/IDE glue only.
 */
class EnvironmentEditorHeaderProvider : EditorNotificationProvider, DumbAware {
    override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? =
        if (file.extension != "http" || !file.isInLocalFileSystem) null else Function { editor -> EnvironmentHeaderPanel(project, editor, file) }
}

private class EnvironmentHeaderPanel(project: Project, private val editor: FileEditor, private val file: VirtualFile) : EditorNotificationPanel(editor, Status.Info) {
    private val service = project.getService(HttpClientService::class.java)
    private val items = DefaultComboBoxModel<String>()
    private val combo = JComboBox(items)
    private var model: EnvironmentPickerModel? = null

    // A new model each time the panel is shown; its choice listener is removed when the panel is hidden or replaced.
    private fun newModel(): EnvironmentPickerModel {
        val scope = Disposer.newDisposable(editor, "EnvironmentHeaderPanel")
        return EnvironmentPickerModel(
            { service.environments(Path.of(file.path)).map { it.name } }, { service.environmentChoice }, { service.environmentChoice = it },
            { listener -> service.onEnvironmentChoice(scope, listener); { Disposer.dispose(scope) } },
            { ApplicationManager.getApplication().executeOnPooledThread(it) }, { SwingUtilities.invokeLater(it) },
        ) { state ->
            setItems(state.items.map { it.label })
            if (combo.selectedIndex != state.selected) combo.selectedIndex = state.selected
            combo.toolTipText = state.hint
        }
    }

    // Update the one model in place: giving the combo a new model hides its popup (BasicComboPopup), and the list is
    // reloaded right as it opens, so a new model would close it at once.
    private fun setItems(labels: List<String>) {
        if ((0 until items.size).map { items.getElementAt(it) } == labels) return
        items.removeAllElements()
        items.addAll(labels)
        if (combo.isPopupVisible) { combo.hidePopup(); combo.showPopup() }   // resize the open list to the new entries
    }

    init {
        text("Environment:")
        add(combo)
        createActionLabel("Help") { openGuide() }
        combo.addActionListener { model?.select(combo.selectedIndex) }
        // Re-read the env file whenever the list is about to open (mouse or keyboard).
        combo.addPopupMenuListener(object : PopupMenuListener {
            override fun popupMenuWillBecomeVisible(e: PopupMenuEvent?) { model?.reload() }
            override fun popupMenuWillBecomeInvisible(e: PopupMenuEvent?) = Unit
            override fun popupMenuCanceled(e: PopupMenuEvent?) = Unit
        })
    }

    override fun addNotify() {
        super.addNotify()
        model?.dispose()
        model = newModel().also { it.start() }
    }

    override fun removeNotify() {
        model?.dispose()
        model = null
        super.removeNotify()
    }
}
