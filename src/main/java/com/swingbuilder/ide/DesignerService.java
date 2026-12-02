package com.swingbuilder.ide;

import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.model.FormModel;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.FileEditorManagerEvent;
import com.intellij.openapi.fileEditor.FileEditorManagerListener;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import org.jetbrains.annotations.NotNull;

/**
 * 项目级服务：把当前打开的 .java 文件与设计器绑定，切文件时自动载入模型。
 */
@Service(Service.Level.PROJECT)
public final class DesignerService {

    private final Project project;
    private DesignerPanel panel;
    private ToolWindow toolWindow;
    private VirtualFile currentFile;

    private DesignerService(Project project) {
        this.project = project;
        subscribeFileEditorEvents();
    }

    public static DesignerService getInstance(Project project) {
        return project.getService(DesignerService.class);
    }

    void attach(DesignerPanel panel, ToolWindow window) {
        this.panel = panel;
        this.toolWindow = window;
        // 工具窗口创建后，若已有打开的可设计文件则立即载入
        VirtualFile f = FileEditorManager.getInstance(project).getSelectedFiles().length > 0
                ? FileEditorManager.getInstance(project).getSelectedFiles()[0]
                : null;
        if (f != null) {
            tryOpen(f);
        }
    }

    private void subscribeFileEditorEvents() {
        project.getMessageBus().connect().subscribe(
                FileEditorManagerListener.FILE_EDITOR_MANAGER,
                new FileEditorManagerListener() {
                    @Override
                    public void selectionChanged(@NotNull FileEditorManagerEvent event) {
                        VirtualFile f = event.getNewFile();
                        if (f != null) {
                            tryOpen(f);
                        }
                    }
                });
    }

    /**
     * 若文件是 Swing Builder 窗体（含模型注释块），则载入设计器。
     *
     * @return 是否成功载入（false 表示不是设计文件或载入失败）
     */
    public boolean tryOpen(VirtualFile file) {
        if (panel == null || file == null || file.isDirectory()) {
            return false;
        }
        if (!"java".equalsIgnoreCase(file.getExtension())) {
            return false;
        }
        String text;
        try {
            text = new String(file.contentsToByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return false;
        }
        if (!text.contains(ModelSerializer.MODEL_BEGIN)) {
            return false;
        }
        String base = file.getNameWithoutExtension();
        FormModel m = ModelSerializer.fromSource(text, base);
        if (m == null) {
            return false;
        }
        currentFile = file;
        panel.bindFile(file, m);
        showToolWindow();
        return true;
    }

    /**
     * 把已有的普通 Swing 源码「识别」为设计文件。
     * <p>
     * 场景：用户手上有以前写的 Swing 界面（或别的工具生成的），
     * 里面没有设计数据标记，但结构是标准的 initComponents 风格。
     * 这个方法从源码里反推出控件树，转成设计模型，
     * 之后就能继续可视化编辑，并把设计数据写回文件。
     */
    public void importAsForm(VirtualFile file) {
        if (panel == null || file == null) {
            return;
        }
        String text;
        try {
            text = new String(file.contentsToByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return;
        }
        FormModel model = SwingSourceImporter.parse(text,
                file.getNameWithoutExtension());
        if (model == null) {
            return;
        }
        currentFile = file;
        panel.bindFile(file, model);
        showToolWindow();
        // 立刻写回：把设计数据标记补进文件，下次打开就能自动识别
        panel.requestGenerate();
    }

    /** 新建窗体后主动绑定 */
    public void openNewForm(VirtualFile file, FormModel model) {
        if (panel == null) {
            return;
        }
        currentFile = file;
        panel.bindFile(file, model);
        showToolWindow();
    }

    private void showToolWindow() {
        if (toolWindow == null) {
            toolWindow = ToolWindowManager.getInstance(project)
                    .getToolWindow(DesignerToolWindowFactory.TOOL_WINDOW_ID);
        }
        if (toolWindow != null && !toolWindow.isVisible()) {
            toolWindow.activate(null, false);
        }
    }

    public DesignerPanel getPanel() {
        return panel;
    }

    /** 工具窗口 "AI" 页那份面板 */
    private com.swingbuilder.ai.AiPanel tabAiPanel;

    void setTabAiPanel(com.swingbuilder.ai.AiPanel p) {
        this.tabAiPanel = p;
    }

    public com.swingbuilder.ai.AiPanel getTabAiPanel() {
        return tabAiPanel;
    }

    /** 把工具窗口切到 "AI" 页；没有该页时返回 false */
    public boolean showAiTab() {
        if (toolWindow == null) {
            return false;
        }
        com.intellij.ui.content.ContentManager cm = toolWindow.getContentManager();
        for (com.intellij.ui.content.Content c : cm.getContents()) {
            if ("AI".equals(c.getDisplayName()) && c.getComponent() == tabAiPanel) {
                cm.setSelectedContent(c);
                return true;
            }
        }
        return false;
    }

    public VirtualFile getCurrentFile() {
        return currentFile;
    }
}