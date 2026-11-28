package com.swingbuilder.ide;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowFactory;
import com.intellij.ui.content.Content;
import org.jetbrains.annotations.NotNull;

/**
 * 注册右侧 "Swing Builder" 工具窗口。
 * <p>
 * 窗口里两页：
 * <ul>
 *   <li><b>设计器</b> — 画布与属性（右侧竖栏里也内嵌了一份 AI 面板）</li>
 *   <li><b>AI</b> — 一个独立的 AI 界面，与内嵌那份共享同一会话</li>
 * </ul>
 * 为什么再放一页 AI：标签栏常驻、比竖栏里的小面板宽敞，
 * 适合长时间写需求。
 * <p>
 * 注意：Swing 组件不能同时挂在两个父容器里，所以这一页必须
 * 是**独立的第二个 AiPanel 实例**，靠共享的 {@link com.swingbuilder.ai.AiSession}
 * 保持内容一致。
 */
public class DesignerToolWindowFactory implements ToolWindowFactory {

    public static final String TOOL_WINDOW_ID = "Swing Builder";

    @Override
    public void createToolWindowContent(@NotNull Project project, @NotNull ToolWindow toolWindow) {
        DesignerPanel panel = new DesignerPanel(project);

        // 第一页：设计器
        // 走兼容层，避开 ContentFactory.getInstance() 在 2022.x 不存在的问题
        Content content = PlatformCompat.createContent(panel, "设计器", false);
        toolWindow.getContentManager().addContent(content);

        // 第二页：AI（独立实例，与内嵌面板共享会话）
        com.swingbuilder.ai.AiPanel tabAi = panel.createSharedAiPanel();
        if (tabAi != null) {
            Content aiContent = PlatformCompat.createContent(tabAi, "AI", false);
            toolWindow.getContentManager().addContent(aiContent);
            // 让服务能拿到这一页，供菜单动作切换过来
            DesignerService.getInstance(project).setTabAiPanel(tabAi);
        }

        // 挂到项目级服务，供 Action 与文件切换监听使用
        DesignerService.getInstance(project).attach(panel, toolWindow);
    }

    @Override
    public boolean shouldBeAvailable(@NotNull Project project) {
        return true;
    }
}