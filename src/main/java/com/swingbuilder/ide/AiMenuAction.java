package com.swingbuilder.ide;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.swingbuilder.ai.AiPanel;
import org.jetbrains.annotations.NotNull;

/**
 * 主菜单里的「Swing Builder」入口。
 * <p>
 * 菜单栏是常驻的，工具窗口可能被关掉或收起，所以这个动作的职责是：
 * 把工具窗口唤起来、把焦点放到 AI 面板的需求框，
 * 让用户从菜单点一下就能直接开始写需求。
 * <p>
 * 顺带在面板不可用时给出明确提示，而不是静默失败
 * —— 菜单动作最容易犯的毛病就是点了没反应。
 */
public class AiMenuAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) {
            return;
        }
        open(project, 0);
    }

    /**
     * 尝试打开 AI 面板。
     *
     * @param attempt 第几次尝试。工具窗口创建是异步的，
     *                首次拿不到面板时稍后重试，最多 10 次（约 1 秒）
     */
    private void open(Project project, int attempt) {
        DesignerPanel panel = DesignerService.getInstance(project).getPanel();

        if (panel == null) {
            ToolWindow tw = ToolWindowManager.getInstance(project)
                    .getToolWindow(DesignerToolWindowFactory.TOOL_WINDOW_ID);
            if (tw == null) {
                Messages.showInfoMessage(project,
                        "Swing Builder 面板尚未初始化，请稍后再试。",
                        "Swing Builder AI");
                return;
            }
            if (attempt == 0) {
                tw.activate(null, true);
            }
            if (attempt < 10) {
                javax.swing.Timer t = new javax.swing.Timer(100,
                        ev -> open(project, attempt + 1));
                t.setRepeats(false);
                t.start();
            }
            return;
        }

        AiPanel ai = panel.getAiPanel();
        if (ai == null) {
            Messages.showInfoMessage(project,
                    "AI 面板尚未就绪，请稍后再试。", "Swing Builder AI");
            return;
        }

        ToolWindow tw = ToolWindowManager.getInstance(project)
                .getToolWindow(DesignerToolWindowFactory.TOOL_WINDOW_ID);
        if (tw != null && !tw.isVisible()) {
            tw.activate(null, true);
        }

        // 优先切到工具窗口里的 "AI" 页（更宽敞）；没有就聚焦内嵌面板
        boolean switched = DesignerService.getInstance(project).showAiTab();
        if (switched) {
            AiPanel tab = DesignerService.getInstance(project).getTabAiPanel();
            if (tab != null) {
                tab.requestFocus();
                if (DesignerService.getInstance(project).getCurrentFile() == null) {
                    tab.appendStatus("还没有打开窗体，先打开一个 Swing 窗体文件");
                }
                return;
            }
        }

        if (DesignerService.getInstance(project).getCurrentFile() == null) {
            ai.appendStatus("还没有打开窗体，先打开一个 Swing 窗体文件");
        }
        ai.requestFocus();
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        // 始终可用：即使还没打开窗体，点了也能引导用户
        e.getPresentation().setEnabledAndVisible(true);
    }
}