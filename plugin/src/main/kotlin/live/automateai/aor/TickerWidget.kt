package live.automateai.aor

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.CustomStatusBarWidget
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.ui.components.JBLabel
import javax.swing.JComponent
import javax.swing.Timer

/**
 * In the real IDE frame the IDE's own status bar carries Junie's state and the last results at native height (review r2 #6),
 * next to caret position, encoding and file type. The big yellow ticker stays at the bottom of the arena tab:
 * the status bar does not grow for a tall widget (08.12 run36), which was the art director's risk 1.
 */
class TickerWidgetFactory : StatusBarWidgetFactory {
    override fun getId() = "aor.ticker"
    override fun getDisplayName() = "Accept or Reject ticker"
    override fun isAvailable(project: Project) = System.getProperty("aor.frame") == "ide"
    override fun createWidget(project: Project): StatusBarWidget = TickerWidget(project)
    override fun canBeEnabledOn(statusBar: StatusBar) = true
}

private class TickerWidget(private val project: Project) : CustomStatusBarWidget {
    private val label = JBLabel().apply { foreground = Booth.GOLD }
    private val poll = Timer(150)   /* same state as the ticker within a frame or two (review r4 saw them disagree) */ { label.text = Game.of(project).statusLine().take(140) }.apply { start() }
    override fun ID() = "aor.ticker"
    override fun getComponent(): JComponent = label
    override fun install(statusBar: StatusBar) {}
    override fun dispose() { poll.stop() }
}
