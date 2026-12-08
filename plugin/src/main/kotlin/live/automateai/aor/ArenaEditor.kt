package live.automateai.aor

import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorPolicy
import com.intellij.openapi.fileEditor.FileEditorProvider
import com.intellij.openapi.fileEditor.FileEditorState
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.LightVirtualFile
import java.beans.PropertyChangeListener
import javax.swing.JComponent

/** The arena as a real editor tab in the IntelliJ main window (review r2 #1): the tab row, toolbar, stripe and status bar are the IDE's own. */
class ArenaFile(val project: Project) : LightVirtualFile("Arena · Accept or Reject") {
    init { isWritable = false }
}

class ArenaEditorProvider : FileEditorProvider, DumbAware {
    override fun accept(project: Project, file: VirtualFile) = file is ArenaFile
    override fun acceptRequiresReadAction() = false
    override fun createEditor(project: Project, file: VirtualFile): FileEditor = ArenaEditor(file as ArenaFile)
    override fun getEditorTypeId() = "aor-arena"
    override fun getPolicy() = FileEditorPolicy.HIDE_DEFAULT_EDITOR
}

class ArenaEditor(private val file: ArenaFile) : UserDataHolderBase(), FileEditor {
    private val game = Game.of(file.project)
    override fun getComponent(): JComponent = game.root
    override fun getPreferredFocusedComponent(): JComponent = game.root
    override fun getName() = "Arena"
    override fun setState(state: FileEditorState) {}
    override fun isModified() = false
    override fun isValid() = true
    override fun addPropertyChangeListener(listener: PropertyChangeListener) {}
    override fun removePropertyChangeListener(listener: PropertyChangeListener) {}
    override fun getFile(): VirtualFile = file
    override fun dispose() {}
}
