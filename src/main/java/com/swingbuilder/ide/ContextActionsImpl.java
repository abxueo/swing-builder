package com.swingbuilder.ide;

import com.swingbuilder.designer.ContextMenuBuilder;
import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.designer.LayoutSimulator;
import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;

import java.util.ArrayList;
import java.util.List;

/**
 * 右键菜单的具体动作实现。
 */
class ContextActionsImpl implements ContextMenuBuilder.Actions {

    private final DesignerCanvas canvas;
    private final Project project;
    /** 取当前目标源码文本；为 null 表示拿不到（例如还没绑定文件） */
    private final java.util.function.Supplier<String> sourceSupplier;

    ContextActionsImpl(DesignerCanvas canvas, Project project) {
        this(canvas, project, null);
    }

    ContextActionsImpl(DesignerCanvas canvas, Project project,
                       java.util.function.Supplier<String> sourceSupplier) {
        this.canvas = canvas;
        this.project = project;
        this.sourceSupplier = sourceSupplier;
    }

    private FormModel model() {
        return canvas.getModel();
    }

    /** 当前绑定的目标文件，用于 AI 生成与语法修复 */
    private com.intellij.openapi.vfs.VirtualFile targetFile;

    void setTargetFile(com.intellij.openapi.vfs.VirtualFile f) {
        this.targetFile = f;
    }

    private void changed() {
        canvas.invalidateLayoutCache();
        canvas.repaint();
        if (model() != null) {
            model().dirty = true;
        }
    }

    // ---------------------------------------------------------------- 编辑

    @Override
    public void duplicate(WidgetNode node) {
        if (node == null || model() == null || node == model().root) {
            return;
        }
        WidgetNode parent = model().parentOf(node);
        if (parent == null) {
            return;
        }
        WidgetNode copy = node.copy();
        // 复制体整体重新命名，避免字段重名
        renameTree(copy);

        // 偏移 8px，避免完全重合看不见
        boolean free = "null".equals(parent.layout == null ? "null" : parent.layout);
        if (free) {
            copy.x = Math.min(node.x + 8, Math.max(0, parent.w - copy.w));
            copy.y = Math.min(node.y + 8, Math.max(0, parent.h - copy.h));
        }

        parent.children.add(copy);
        canvas.setSelected(copy);
        changed();
    }

    /** 递归给复制的子树重新命名，保证全窗体唯一 */
    private void renameTree(WidgetNode node) {
        String stem = node.name.replaceAll("\\d+$", "");
        if (stem.isEmpty()) {
            stem = "widget";
        }
        int i = 1;
        String candidate = stem + i;
        while (model().nameExists(candidate)) {
            i++;
            candidate = stem + i;
        }
        // 事件方法名里含旧控件名，复制后要清空，避免指向不存在的方法
        node.events.clear();
        node.name = candidate;
        for (WidgetNode c : node.children) {
            renameTree(c);
        }
    }

    @Override
    public void cut(WidgetNode node) {
        if (node == null || node == model().root) {
            return;
        }
        canvas.copyToClipboard(node);
        delete(node);
    }

    @Override
    public void pasteInto(WidgetNode container) {
        if (container == null || model() == null) {
            return;
        }
        if (!WidgetSpec.of(container.type).container) {
            Messages.showInfoMessage(project,
                    "「" + container.name + "」不是容器，无法粘贴子控件。", "Swing Builder");
            return;
        }
        WidgetNode proto = canvas.getClipboard();
        if (proto == null) {
            return;
        }
        WidgetNode copy = proto.copy();
        renameTree(copy);

        boolean free = "null".equals(container.layout == null ? "null" : container.layout);
        if (free) {
            // 放在容器内空隙，避免全部叠一起
            int offset = 12 + (container.children.size() % 6) * 10;
            copy.x = Math.min(offset, Math.max(0, container.w - copy.w));
            copy.y = Math.min(offset, Math.max(0, container.h - copy.h));
        } else {
            copy.x = 0;
            copy.y = 0;
        }

        container.children.add(copy);
        if (!free) {
            LayoutSimulator.autoAssignConstraint(container, copy);
        }
        canvas.setSelected(copy);
        changed();
    }

    @Override
    public void delete(WidgetNode node) {
        if (node == null || model() == null || node == model().root) {
            return;
        }
        WidgetNode parent = model().parentOf(node);
        if (parent == null) {
            return;
        }

        // 删除前先收集这个控件（含所有子孙）登记的事件方法
        List<String> eventMethods = collectEventMethods(node);
        if (!eventMethods.isEmpty()) {
            String warn = buildEventWarning(eventMethods);
            if (warn != null) {
                int ok = Messages.showYesNoDialog(project, warn,
                        "删除控件", "一并删除", "取消", Messages.getWarningIcon());
                if (ok != Messages.YES) {
                    return;
                }
            }
        }

        parent.children.remove(node);
        canvas.setSelected(null);
        // 事件方法名从模型里摘掉后，EVENTS 区段生成时会自动清理孤儿方法
        canvas.invalidateLayoutCache();
        changed();
    }

    /** 收集某节点及其整个子树登记的事件方法名 */
    private List<String> collectEventMethods(WidgetNode node) {
        List<String> out = new ArrayList<>();
        collectEventMethods(node, out);
        return out;
    }

    private void collectEventMethods(WidgetNode node, List<String> out) {
        if (node == null) {
            return;
        }
        out.addAll(node.events);
        for (WidgetNode c : node.children) {
            collectEventMethods(c, out);
        }
    }

    /**
     * 检查这些事件方法里有没有用户已写的实质代码。
     * 全是从未改动的 TODO 骨架时返回 null（无需确认，直接删）；
     * 有任何一处被写过，返回提示文案。
     */
    private String buildEventWarning(List<String> methods) {
        String src = currentSource();
        if (src == null || src.isEmpty()) {
            return null;
        }
        String body = com.swingbuilder.codegen.EventGenerator.extractEventsBody(src);
        if (body.isEmpty()) {
            return null;
        }
        List<String> withCode = new ArrayList<>();
        for (String m : methods) {
            if (com.swingbuilder.codegen.EventGenerator.hasUserCode(body, m)) {
                withCode.add(m);
            }
        }
        if (withCode.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("以下事件方法里有你写的代码，删除控件后会一并删除：\n\n");
        for (String m : withCode) {
            sb.append("  · ").append(m).append("()\n");
        }
        sb.append("\n确定要删除吗？");
        return sb.toString();
    }

    /** 取当前目标源码文本 */
    private String currentSource() {
        if (sourceSupplier == null) {
            return null;
        }
        try {
            return sourceSupplier.get();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void editItems(WidgetNode node) {
        if (node == null || !WidgetNode.supportsItems(node.type)) {
            return;
        }
        if (ItemEditorDialog.edit(canvas, node)) {
            changed();
            canvas.repaint();
        }
    }

    @Override
    public void editGroup(WidgetNode node) {
        if (node == null || !WidgetNode.isGroupable(node.type)) {
            return;
        }
        FormModel m = model();
        if (GroupDialog.edit(canvas, node,
                GroupDialog.collectGroupsFor(m, node.type))) {
            changed();
            canvas.repaint();
        }
    }

    @Override
    public void editTable(WidgetNode node) {
        if (node == null || !"JTable".equals(node.type)) {
            return;
        }
        com.swingbuilder.model.TableData result =
                TableEditorDialog.edit(canvas, node.table);
        if (result == null) {
            return;   // 用户取消
        }
        node.table = result;
        // 顺带把列名同步到 items，保持两个视图一致
        node.items.clear();
        node.items.addAll(result.columns);
        changed();
        canvas.repaint();
    }

    @Override
    public void rename(WidgetNode node) {
        if (node == null || node == model().root) {
            return;
        }
        String input = Messages.showInputDialog(project,
                "新的字段名（合法 Java 标识符，且不能与已有控件重名）：",
                "重命名控件", Messages.getQuestionIcon(), node.name, null);
        if (input == null) {
            return;
        }
        String name = input.trim();
        if (!name.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            Messages.showErrorDialog(project, "不是合法的 Java 标识符。", "Swing Builder");
            return;
        }
        if (model().nameExists(name)) {
            Messages.showErrorDialog(project, "「" + name + "」已被占用。", "Swing Builder");
            return;
        }
        // 事件方法名里含旧名字，重命名后旧事件失效，提示用户
        if (!node.events.isEmpty()) {
            int ok = Messages.showYesNoDialog(project,
                    "该控件已有 " + node.events.size() + " 个事件方法。\n"
                            + "重命名后这些事件的注册会失效（方法名对不上），需要重新创建。\n是否继续？",
                    "Swing Builder", "继续", "取消", Messages.getWarningIcon());
            if (ok != Messages.YES) {
                return;
            }
            node.events.clear();
        }
        node.name = name;
        canvas.setSelected(node);
        changed();
    }

    // ---------------------------------------------------------------- 层级

    @Override
    public void moveToFront(WidgetNode node) {
        if (node == null || model() == null) {
            return;
        }
        WidgetNode parent = model().parentOf(node);
        if (parent != null && parent.children.remove(node)) {
            parent.children.add(node);
            changed();
        }
    }

    @Override
    public void moveToBack(WidgetNode node) {
        if (node == null || model() == null) {
            return;
        }
        WidgetNode parent = model().parentOf(node);
        if (parent != null && parent.children.remove(node)) {
            parent.children.add(0, node);
            changed();
        }
    }

    @Override
    public void alignText(WidgetNode node, String align) {
        if (node == null) {
            return;
        }
        // Swing 的水平对齐常量：0=LEFT 0.5=CENTER 1=RIGHT
        // 通过 client property 存储，生成代码时输出 setHorizontalAlignment
        switch (align) {
            case "left":
                node.flowAlign = "left";
                break;
            case "right":
                node.flowAlign = "right";
                break;
            default:
                node.flowAlign = "center";
        }
        // 文字对齐实际写到节点上，由代码生成器读取
        node.constraint = node.constraint; // 保持其它约束不变
        node.textStyle.align = align;
        changed();
    }

    // ---------------------------------------------------------------- 容器

    @Override
    public void changeLayout(WidgetNode container, String layout) {
        if (container == null) {
            return;
        }
        String old = container.layout == null ? "null" : container.layout;
        container.layout = layout;

        // 从 null 切到布局管理器时，坐标失效，需要补约束
        if (!"null".equals(layout)) {
            for (WidgetNode c : container.children) {
                LayoutSimulator.autoAssignConstraint(container, c);
            }
        } else {
            // 切回 null 布局：给所有子控件一个不重叠的初始位置
            int y = 8;
            for (WidgetNode c : container.children) {
                c.x = 8;
                c.y = y;
                y += c.h + 6;
            }
        }
        changed();
        canvas.repaint();
    }

    @Override
    public void arrangeChildren(WidgetNode container) {
        if (container == null) {
            return;
        }
        String layout = container.layout == null ? "null" : container.layout;
        if ("null".equals(layout)) {
            // 绝对布局：纵向整齐排列
            int y = 8;
            for (WidgetNode c : container.children) {
                c.x = 8;
                c.y = y;
                y += c.h + 6;
            }
        } else if ("BorderLayout".equals(layout)) {
            // 重新分配区域，避免都堆在 CENTER
            List<String> regions = new ArrayList<>(
                    java.util.Arrays.asList("NORTH", "CENTER", "SOUTH", "WEST", "EAST"));
            for (int i = 0; i < container.children.size(); i++) {
                container.children.get(i).constraint = regions.get(i % regions.size());
            }
        } else if ("GridBagLayout".equals(layout)) {
            int cols = Math.max(1, container.gridCols);
            for (int i = 0; i < container.children.size(); i++) {
                WidgetNode c = container.children.get(i);
                c.gridX = i % cols;
                c.gridY = i / cols;
            }
        }
        changed();
    }

    @Override
    public void wrapInPanel(WidgetNode node) {
        if (node == null || model() == null || node == model().root) {
            return;
        }
        WidgetNode parent = model().parentOf(node);
        if (parent == null) {
            return;
        }
        WidgetNode panel = new WidgetNode("JPanel",
                canvas.uniqueName(new WidgetNode("JPanel", "panel1")));
        panel.layout = "null";

        if ("null".equals(parent.layout == null ? "null" : parent.layout)) {
            // 面板正好套住原控件，留 4px 边距
            panel.x = Math.max(0, node.x - 4);
            panel.y = Math.max(0, node.y - 4);
            panel.w = node.w + 8;
            panel.h = node.h + 8;
            node.x = 4;
            node.y = 4;
        } else {
            panel.w = node.w + 8;
            panel.h = node.h + 8;
            panel.constraint = node.constraint;
            node.x = 4;
            node.y = 4;
        }

        int idx = parent.children.indexOf(node);
        parent.children.set(idx, panel);
        panel.children.add(node);
        canvas.setSelected(panel);
        changed();
    }

    @Override
    public void editLayoutParams(WidgetNode container) {
        if (container == null) {
            return;
        }
        new LayoutParamsDialog(project, container, () -> {
            changed();
            canvas.repaint();
        }).show();
    }

    // ---------------------------------------------------------------- 事件

    @Override
    public void createEvent(WidgetNode node, EventSpec spec) {
        if (node == null || spec == null) {
            return;
        }
        String method = EventSpec.methodName(node.name, spec.suffix);
        if (node.events.contains(method)) {
            Messages.showInfoMessage(project,
                    "事件方法 " + method + "() 已存在，直接去源码里编辑即可。\n"
                            + "（它位于 EVENTS 区段，设计器不会覆盖）",
                    "Swing Builder");
            return;
        }

        // 键盘事件先问清楚绑哪个/哪些按键
        if ("KeyPress".equals(spec.suffix)) {
            KeyBindingDialog dlg = new KeyBindingDialog(project, node, method);
            if (!dlg.showAndGet() || !dlg.isConfirmed()) {
                return;
            }
            List<String> keys = dlg.getKeys();
            node.events.add(method);
            node.setKeys(method, keys);
            changed();
            String info = keys.size() == 1
                    ? "已创建事件方法 " + method + "()，绑定按键 " + keys.get(0) + "。"
                    : "已创建事件方法 " + method + "()，绑定 " + keys.size() + " 个按键：\n  "
                    + String.join("\n  ", keys);
            Messages.showInfoMessage(project,
                    info + "\n\n请到 .java 文件的 EVENTS 区段里写业务逻辑。",
                    "Swing Builder");
            return;
        }

        node.events.add(method);
        changed();
        Messages.showInfoMessage(project,
                "已创建事件方法 " + method + "()\n"
                        + "请到 .java 文件的 EVENTS 区段里写业务逻辑。",
                "Swing Builder");
    }

    // ---------------------------------------------------------------- AI

    @Override
    public void aiGenerate(WidgetNode node, String methodName) {
        if (node == null || methodName == null) {
            return;
        }
        com.intellij.openapi.vfs.VirtualFile f = resolveTargetFile();
        if (f == null) {
            Messages.showErrorDialog(project,
                    "尚未绑定源码文件，无法生成代码。\n请先用 Swing Builder 打开一个窗体文件。",
                    "Swing Builder AI");
            return;
        }
        com.swingbuilder.ai.AiCodeFlow.run(project, model(), node, methodName, f);
        // 生成后重新从文件载入，保持设计器与源码同步
        changed();
    }

    @Override
    public void aiAssistant(WidgetNode node) {
        com.intellij.openapi.vfs.VirtualFile f = resolveTargetFile();
        if (f == null) {
            Messages.showErrorDialog(project,
                    "尚未绑定源码文件，无法使用 AI 助手。\n"
                            + "请先用 Swing Builder 打开一个窗体文件。",
                    "Swing Builder AI");
            return;
        }

        // 先问清楚：代码写在一个控件里，还是分到多个控件各自写
        int choice = Messages.showDialog(project,
                "这段代码要写在哪里？\n\n"
                        + "· 单个控件区域：全部逻辑写进一个方法，"
                        + "在需求里 @ 其他控件只是用来读取它们的值\n"
                        + "· 多个控件区域：把逻辑拆开，"
                        + "分别写进各控件自己的方法里",
                "Swing Builder AI",
                new String[]{"单个控件区域", "多个控件区域", "取消"},
                0, Messages.getQuestionIcon());

        if (choice == 2 || choice < 0) {
            return;
        }

        boolean multi = choice == 1;
        com.swingbuilder.ai.AiPanel panel = findAiPanel();
        if (panel == null) {
            // 面板拿不到时退回弹窗式流程
            WidgetNode target = node == null ? model().root : node;
            com.swingbuilder.ai.AiCodeFlow.runAssistant(project, model(), target, f);
            changed();
            return;
        }

        // 选中目标控件，让 AI 面板知道锚点是谁
        if (node != null) {
            canvas.setSelected(node);
        }
        panel.setMultiMode(multi);
        panel.requestFocus();
        panel.appendStatus(multi
                ? "多控件模式：请在需求里 @ 至少 2 个控件"
                : "单控件模式：代码会写进一个方法里");
        changed();
    }

    /** 从画布所在的面板里找常驻 AI 面板 */
    private com.swingbuilder.ai.AiPanel findAiPanel() {
        if (aiPanelSupplier != null) {
            try {
                return aiPanelSupplier.get();
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private java.util.function.Supplier<com.swingbuilder.ai.AiPanel> aiPanelSupplier;

    void setAiPanelSupplier(
            java.util.function.Supplier<com.swingbuilder.ai.AiPanel> s) {
        this.aiPanelSupplier = s;
    }

    @Override
    public void aiReview() {
        com.swingbuilder.ai.AiPanel panel = findAiPanel();
        if (panel == null) {
            Messages.showInfoMessage(project,
                    "AI 面板尚未就绪，请稍后再试。", "Swing Builder AI");
            return;
        }
        if (resolveTargetFile() == null) {
            Messages.showErrorDialog(project,
                    "尚未绑定源码文件，无法检测。\n"
                            + "请先用 Swing Builder 打开一个窗体文件。",
                    "Swing Builder AI");
            return;
        }
        panel.reviewFile();
    }

    @Override
    public void aiFixSyntax() {
        com.intellij.openapi.vfs.VirtualFile f = resolveTargetFile();
        if (f == null) {
            Messages.showErrorDialog(project,
                    "尚未绑定源码文件，无法检查语法。", "Swing Builder AI");
            return;
        }
        String src;
        try {
            src = com.intellij.openapi.application.ReadAction.compute(
                    () -> new String(f.contentsToByteArray(),
                            java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception e) {
            Messages.showErrorDialog(project, "读取文件失败：" + e.getMessage(),
                    "Swing Builder AI");
            return;
        }

        java.util.List<com.swingbuilder.ai.SyntaxChecker.Issue> issues =
                com.swingbuilder.ai.SyntaxChecker.check(project, src, f.getName());
        if (issues.isEmpty()) {
            Messages.showInfoMessage(project, "语法检查通过，没有发现问题。",
                    "Swing Builder AI");
            return;
        }

        com.swingbuilder.ai.FixSyntaxDialog dlg =
                new com.swingbuilder.ai.FixSyntaxDialog(project, src, issues);
        if (!dlg.showAndGet() || !dlg.isApplied()) {
            return;
        }
        String fixed = dlg.getFixedSource();
        if (fixed == null || fixed.isEmpty() || fixed.equals(src)) {
            return;
        }
        try {
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(
                    project, "AI 修复语法", null, () -> {
                        try {
                            f.setBinaryContent(fixed.getBytes(
                                    java.nio.charset.StandardCharsets.UTF_8));
                        } catch (Exception ignored) {
                        }
                    });
            changed();
            Messages.showInfoMessage(project, "已应用修复结果。", "Swing Builder AI");
        } catch (Exception e) {
            Messages.showErrorDialog(project, "写入失败：" + e.getMessage(),
                    "Swing Builder AI");
        }
    }

    /** 取目标文件：优先用外部注入的，其次从 supplier 所在面板推断 */
    private com.intellij.openapi.vfs.VirtualFile resolveTargetFile() {
        if (targetFile != null) {
            return targetFile;
        }
        return fileSupplier == null ? null : fileSupplier.get();
    }

    private java.util.function.Supplier<com.intellij.openapi.vfs.VirtualFile> fileSupplier;

    void setFileSupplier(
            java.util.function.Supplier<com.intellij.openapi.vfs.VirtualFile> s) {
        this.fileSupplier = s;
    }
}