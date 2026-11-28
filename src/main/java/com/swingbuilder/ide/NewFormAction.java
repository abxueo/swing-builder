package com.swingbuilder.ide;

import com.swingbuilder.codegen.CodeGenerator;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;

/**
 * New 菜单里的 "Swing 窗体"：弹配置框 -> 生成完整可运行 Java 文件 -> 绑定设计器。
 */
public class NewFormAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) {
            return;
        }
        VirtualFile dir = e.getData(CommonDataKeys.VIRTUAL_FILE);
        if (dir != null && !dir.isDirectory()) {
            dir = dir.getParent();
        }

        NewFormDialog dialog = new NewFormDialog(project, dir);
        if (!dialog.showAndGet()) {
            return;
        }

        NewFormDialog.Result cfg = dialog.getResult();
        VirtualFile targetDir = cfg.directory;
        if (targetDir == null) {
            Messages.showErrorDialog(project, "请选择一个有效的目标目录", "Swing Builder");
            return;
        }

        // 组装模型
        com.swingbuilder.model.FormModel model = new com.swingbuilder.model.FormModel();
        model.className = cfg.className;
        model.packageName = cfg.packageName;
        model.superClass = cfg.superClass;
        model.width = cfg.width;
        model.height = cfg.height;
        model.title = cfg.title;
        model.root = new com.swingbuilder.model.WidgetNode("JPanel", "mainPanel");
        model.root.layout = "null";
        model.root.w = cfg.width;
        model.root.h = cfg.height;

        // 生成器内部已包含 CODE / EVENTS / MODEL 三个区段，无需再手工拼装
        final String content = CodeGenerator.generateFullFile(model, "");
        final String fileName = cfg.className + ".java";

        WriteCommandAction.runWriteCommandAction(project, "新建 Swing 窗体", null, () -> {
            try {
                VirtualFile existing = targetDir.findChild(fileName);
                if (existing != null) {
                    Messages.showErrorDialog(project, "文件已存在：" + fileName, "Swing Builder");
                    return;
                }
                VirtualFile newFile = targetDir.createChildData(this, fileName);
                newFile.setBinaryContent(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));

                com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
                        .openFile(newFile, true);

                DesignerService.getInstance(project).openNewForm(newFile, model);
                model.dirty = false;
            } catch (Exception ex) {
                Messages.showErrorDialog(project, "创建失败：" + ex.getMessage(), "Swing Builder");
            }
        });
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        e.getPresentation().setEnabledAndVisible(e.getProject() != null);
    }
}