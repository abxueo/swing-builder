package com.swingbuilder.ide;

import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.fileChooser.FileChooser;
import com.intellij.openapi.fileChooser.FileChooserDescriptor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;

/**
 * 手动选择一个设计文件打开。
 * <p>
 * 为什么需要：自动识别只在「切到某个编辑器」时被动触发，
 * 而且要求文件必须在项目里。用户手上可能有项目外的 .java 设计文件，
 * 或者想直接从磁盘挑一个打开，这时就得有个主动入口。
 */
public class OpenDesignFileAction extends AnAction {

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) {
            return;
        }
        FileChooserDescriptor desc = new FileChooserDescriptor(
                true, false, false, false,
                false, false);
        desc.setTitle("打开 Swing Builder 设计文件");
        desc.setDescription("选择由 Swing Builder 生成的 .java 文件"
                + "（文件内含设计数据标记）");

        VirtualFile file = FileChooser.chooseFile(desc, project, null);
        if (file == null) {
            return;
        }
        if (!"java".equalsIgnoreCase(file.getExtension())) {
            Messages.showWarningDialog(project,
                    "请选择 .java 文件。", "Swing Builder");
            return;
        }
        DesignerService svc = DesignerService.getInstance(project);
        if (!svc.tryOpen(file)) {
            // 不是设计文件时给出可操作的提示，而不是静默失败
            int go = Messages.showYesNoDialog(project,
                    "这个文件里没有 Swing Builder 的设计数据，无法直接打开设计视图。\n\n"
                            + "要不要把它「识别」为设计文件？\n"
                            + "（会读取其中的控件结构，之后可继续可视化编辑）",
                    "不是设计文件", "识别它", "取消",
                    Messages.getQuestionIcon());
            if (go == Messages.YES) {
                svc.importAsForm(file);
            }
        }
    }

    @Override
    public void update(@NotNull AnActionEvent e) {
        e.getPresentation().setEnabled(e.getProject() != null);
    }
}