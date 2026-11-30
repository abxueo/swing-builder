package com.swingbuilder.ai;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 事件代码生成的完整流程编排。
 * <p>
 * 从「用户描述需求」到「代码落盘」再到「语法检查与修复」，
 * 全部流程集中在这里，便于统一处理异常与用户取消。
 */
public final class AiCodeFlow {

    private AiCodeFlow() {
    }

    /**
     * 独立入口：AI 助手。任何控件都能用，不要求已创建事件。
     * <p>
     * 两种落盘方式：
     * <ul>
     *   <li>目标是已有事件方法 → 替换该方法体</li>
     *   <li>目标是新建方法 → 把生成的代码包成一个 private 方法，
     *       插到 EVENTS 区段末尾，并可选地挂到控件的事件上</li>
     * </ul>
     */
    public static boolean runAssistant(Project project, FormModel model,
                                       WidgetNode widget, VirtualFile targetFile) {
        if (project == null || targetFile == null || model == null) {
            return false;
        }
        AiSettings settings = AiSettings.getInstance();
        if (!settings.isConfigured()) {
            int go = Messages.showYesNoDialog(project,
                    "尚未配置 AI 接口。\n\n是否现在去设置里填写 API Key？",
                    "Swing Builder AI", "去设置", "取消", Messages.getQuestionIcon());
            if (go == Messages.YES) {
                com.intellij.openapi.options.ShowSettingsUtil.getInstance()
                        .showSettingsDialog(project, AiConfigurable.class);
            }
            return false;
        }

        String source = readSource(project, targetFile);
        if (source == null || source.isEmpty()) {
            Messages.showErrorDialog(project, "无法读取目标文件内容。", "Swing Builder AI");
            return false;
        }

        AiAssistantDialog dlg = new AiAssistantDialog(project, model, widget,
                () -> readSource(project, targetFile));
        if (!dlg.showAndGet() || !dlg.isApplied()) {
            return false;
        }
        String code = dlg.getGeneratedCode();
        if (code == null || code.trim().isEmpty()) {
            return false;
        }

        String target = dlg.getTargetMethod();
        String newName = dlg.getNewMethodName();
        String updated;

        if (target != null && !target.isEmpty()) {
            // ---- 已有事件方法：替换方法体
            if (MethodLocator.find(source, target) == null) {
                Messages.showErrorDialog(project,
                        "在文件里找不到方法 " + target + "()。", "Swing Builder AI");
                return false;
            }
            MethodLocator.Span span = MethodLocator.find(source, target);
            if (!MethodLocator.isPlaceholder(span.body)) {
                int ok = Messages.showYesNoDialog(project,
                        "方法 " + target + "() 里已有代码。\n\n"
                                + "应用 AI 生成的内容会覆盖现有实现。是否继续？",
                        "Swing Builder AI", "覆盖", "取消", Messages.getWarningIcon());
                if (ok != Messages.YES) {
                    return false;
                }
            }
            updated = MethodLocator.replaceBody(source, target, code);
        } else {
            // ---- 新建方法：包成 private 方法插进 EVENTS 区
            if (newName == null || newName.isEmpty()) {
                Messages.showErrorDialog(project, "方法名不能为空。", "Swing Builder AI");
                return false;
            }
            if (MethodLocator.find(source, newName) != null) {
                int ok = Messages.showYesNoDialog(project,
                        "方法 " + newName + "() 已存在，是否覆盖它的实现？",
                        "Swing Builder AI", "覆盖", "取消", Messages.getWarningIcon());
                if (ok != Messages.YES) {
                    return false;
                }
                updated = MethodLocator.replaceBody(source, newName, code);
            } else {
                updated = insertHelperMethod(source, newName, code);
                if (updated == null) {
                    Messages.showErrorDialog(project,
                            "找不到 EVENTS 区段，无法插入新方法。\n"
                                    + "请确认文件是由 Swing Builder 生成的。",
                            "Swing Builder AI");
                    return false;
                }
            }
        }

        if (updated.equals(source)) {
            Messages.showErrorDialog(project, "代码未发生改动。", "Swing Builder AI");
            return false;
        }

        // ---- 语法检查
        List<SyntaxChecker.Issue> issues = SyntaxChecker.check(
                project, updated, targetFile.getName());
        if (!issues.isEmpty()) {
            FixSyntaxDialog fixDlg = new FixSyntaxDialog(project, updated, issues);
            if (!fixDlg.showAndGet() || !fixDlg.isApplied()) {
                int go = Messages.showYesNoDialog(project,
                        "代码存在 " + issues.size() + " 处语法问题，仍要写入文件吗？\n\n"
                                + SyntaxChecker.joinIssues(issues),
                        "Swing Builder AI", "仍然写入", "取消", Messages.getWarningIcon());
                if (go != Messages.YES) {
                    return false;
                }
            } else {
                String fixed = fixDlg.getFixedSource();
                if (fixed != null && !fixed.isEmpty()) {
                    updated = fixed;
                }
            }
        }

        writeSource(project, targetFile, updated);

        List<SyntaxChecker.Issue> finalIssues = SyntaxChecker.check(
                project, updated, targetFile.getName());
        notifyResult(project,
                target != null && !target.isEmpty() ? target : (newName + "()"),
                finalIssues);
        return true;
    }

    /**
     * 把生成的方法体包成一个 private 方法，插到 EVENTS 区段末尾。
     * <p>
     * 方法**不带事件参数**。原因：这是独立辅助方法，不参与事件分发，
     * 带 ActionEvent 参数反而限制模型只能用 ActionEvent 的成员
     * （比如写 e.consume() 会编译不过，那是 InputEvent 的方法）。
     * 需要事件对象时，由用户自己改成带参数的方法，或绑到具体事件上。
     */
    public static String insertHelperMethod(String source, String methodName, String body) {
        int endIdx = source.indexOf(com.swingbuilder.codegen.EventGenerator.EVENTS_END);
        if (endIdx < 0) {
            return null;
        }
        // 定位 EVENTS_END 所在行的行首
        int lineStart = source.lastIndexOf('\n', endIdx);
        if (lineStart < 0) {
            lineStart = 0;
        } else {
            lineStart++;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("    /**\n");
        sb.append("     * 由 AI 生成 — ").append(methodName).append('\n');
        sb.append("     */\n");
        sb.append("    private void ").append(methodName).append("() {\n");
        for (String line : body.split("\\R")) {
            if (line.trim().isEmpty()) {
                sb.append('\n');
            } else {
                sb.append("        ").append(line).append('\n');
            }
        }
        sb.append("    }\n\n");

        return source.substring(0, lineStart) + sb + source.substring(lineStart);
    }

    /**
     * 执行一次完整的 AI 生成流程。
     *
     * @param project   当前项目
     * @param model     窗体模型
     * @param widget    目标控件
     * @param methodName 目标事件方法名
     * @param targetFile 目标源码文件
     * @return 是否真的改了文件
     */
    public static boolean run(Project project, FormModel model, WidgetNode widget,
                              String methodName, VirtualFile targetFile) {
        if (project == null || targetFile == null || widget == null) {
            return false;
        }

        // ---- 0. 配置检查
        AiSettings settings = AiSettings.getInstance();
        if (!settings.isConfigured()) {
            int go = Messages.showYesNoDialog(project,
                    "尚未配置 AI 接口。\n\n是否现在去设置里填写 API Key？",
                    "Swing Builder AI", "去设置", "取消", Messages.getQuestionIcon());
            if (go == Messages.YES) {
                com.intellij.openapi.options.ShowSettingsUtil.getInstance()
                        .showSettingsDialog(project, AiConfigurable.class);
            }
            return false;
        }

        // ---- 1. 读取当前源码
        String source = readSource(project, targetFile);
        if (source == null || source.isEmpty()) {
            Messages.showErrorDialog(project, "无法读取目标文件内容。", "Swing Builder AI");
            return false;
        }

        // ---- 2. 组装任务上下文
        PromptBuilder.Task task = new PromptBuilder.Task();
        task.model = model;
        task.widget = widget;
        task.methodName = methodName;
        MethodLocator.Span span = MethodLocator.find(source, methodName);
        task.currentBody = span == null ? "" : span.body;
        task.otherWidgets = collectOtherWidgets(model, widget);
        task.requirement = "";
        // 已有内容时先判断是否已经满足，避免重复堆代码
        task.askSatisfied = !MethodLocator.isPlaceholder(task.currentBody);

        // ---- 3. 让用户描述需求并生成
        AiGenDialog genDlg = new AiGenDialog(project, task, () -> source);
        if (!genDlg.showAndGet() || !genDlg.isApplied()) {
            return false;
        }
        String body = genDlg.getGeneratedBody();
        if (body == null || body.trim().isEmpty()) {
            return false;
        }

        // ---- 4. 定位并替换方法体
        if (MethodLocator.find(source, methodName) == null) {
            Messages.showErrorDialog(project,
                    "在文件里找不到方法 " + methodName + "()。\n"
                            + "可能它被手动删除了，请重新创建事件。",
                    "Swing Builder AI");
            return false;
        }

        String before = MethodLocator.find(source, methodName).body;
        boolean hadLogic = !MethodLocator.isPlaceholder(before);
        if (hadLogic) {
            int ok = Messages.showYesNoDialog(project,
                    "方法 " + methodName + "() 里已有代码。\n\n"
                            + "应用 AI 生成的内容会覆盖现有实现。是否继续？",
                    "Swing Builder AI", "覆盖", "取消", Messages.getWarningIcon());
            if (ok != Messages.YES) {
                return false;
            }
        }

        String updated = MethodLocator.replaceBody(source, methodName, body);
        if (updated.equals(source)) {
            Messages.showErrorDialog(project, "替换方法体失败，源码未改动。",
                    "Swing Builder AI");
            return false;
        }

        // ---- 5. 语法检查
        List<SyntaxChecker.Issue> issues = SyntaxChecker.check(
                project, updated, targetFile.getName());

        if (!issues.isEmpty()) {
            FixSyntaxDialog fixDlg = new FixSyntaxDialog(project, updated, issues);
            if (!fixDlg.showAndGet() || !fixDlg.isApplied()) {
                // 用户放弃修复，问是否仍写入
                int go = Messages.showYesNoDialog(project,
                        "代码存在 " + issues.size() + " 处语法问题，仍要写入文件吗？\n\n"
                                + SyntaxChecker.joinIssues(issues),
                        "Swing Builder AI", "仍然写入", "取消", Messages.getWarningIcon());
                if (go != Messages.YES) {
                    return false;
                }
            } else {
                String fixed = fixDlg.getFixedSource();
                if (fixed != null && !fixed.isEmpty()) {
                    updated = fixed;
                }
            }
        }

        // ---- 6. 写入文件
        writeSource(project, targetFile, updated);

        // ---- 7. 结果提示
        List<SyntaxChecker.Issue> finalIssues = SyntaxChecker.check(
                project, updated, targetFile.getName());
        notifyResult(project, methodName, finalIssues);
        return true;
    }

    // ------------------------------------------------------------ 辅助

    /** 收集同类里其他控件的字段信息，供模型引用 */
    private static List<String> collectOtherWidgets(FormModel model, WidgetNode self) {
        List<String> out = new ArrayList<>();
        if (model == null) {
            return out;
        }
        int count = 0;
        for (WidgetNode n : model.allNodes()) {
            if (n == self || n == model.root) {
                continue;
            }
            if (count++ >= 15) {
                break;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(n.type).append(' ').append(n.name);
            if (n.text != null && !n.text.isEmpty()) {
                sb.append("  // 文本：").append(n.text);
            }
            out.add(sb.toString());
        }
        return out;
    }

    /** 读文件内容，优先取编辑器里未保存的版本 */
    private static String readSource(Project project, VirtualFile file) {
        try {
            // 访问 Document / VFS 必须在 read action 内
            return com.intellij.openapi.application.ReadAction.compute(() -> {
                Document doc = FileDocumentManager.getInstance().getDocument(file);
                if (doc != null) {
                    return doc.getText();
                }
                return new String(file.contentsToByteArray(),
                        java.nio.charset.StandardCharsets.UTF_8);
            });
        } catch (Exception e) {
            return null;
        }
    }

    /** 写回文件，走标准命令以便 Ctrl+Z 可撤销 */
    private static void writeSource(Project project, VirtualFile file, String content) {
        Document doc = com.intellij.openapi.application.ReadAction.compute(
                () -> FileDocumentManager.getInstance().getDocument(file));
        if (doc != null) {
            WriteCommandAction.runWriteCommandAction(project, "AI 生成事件代码", null, () -> {
                doc.setText(content);
                FileDocumentManager.getInstance().saveDocument(doc);
            });
        } else {
            WriteCommandAction.runWriteCommandAction(project, "AI 生成事件代码", null, () -> {
                try {
                    file.setBinaryContent(content.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception ignored) {
                }
            });
        }
    }

    private static void notifyResult(Project project, String methodName,
                                     List<SyntaxChecker.Issue> issues) {
        String title = "Swing Builder AI";
        String msg;
        NotificationType type;
        if (issues.isEmpty()) {
            msg = "已生成并应用 " + methodName + "() 的实现，语法检查通过。";
            type = NotificationType.INFORMATION;
        } else {
            msg = "已应用 " + methodName + "()，但仍有 " + issues.size()
                    + " 处语法问题。可再次右键 → AI 修复语法。";
            type = NotificationType.WARNING;
        }
        NotificationGroupManager.getInstance()
                .getNotificationGroup("SwingBuilder.Notification")
                .createNotification(title, msg, type)
                .notify(project);
    }
}