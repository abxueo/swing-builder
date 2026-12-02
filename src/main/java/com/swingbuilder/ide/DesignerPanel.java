package com.swingbuilder.ide;

import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.codegen.ModelSerializer;
import com.swingbuilder.codegen.SourceWriter;
import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.designer.ContextMenuBuilder;
import com.swingbuilder.designer.PalettePanel;
import com.swingbuilder.designer.PropertyPanel;
import com.swingbuilder.model.FormModel;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.JBSplitter;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionEvent;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;

/**
 * Swing Builder 主设计器面板。
 */
public class DesignerPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** 生成防抖延迟：拖拽过程中不要每次都重写文件 */
    private static final int GENERATE_DELAY_MS = 450;

    private final Project project;

    private final DesignerCanvas canvas = new DesignerCanvas();
    private final PropertyPanel propertyPanel;
    private final PalettePanel palettePanel;

    private FormModel model;
    private VirtualFile targetFile;
    /** 右键菜单动作实例，需要在绑定文件时注入目标文件供 AI 使用 */
    private ContextActionsImpl contextActions;
    /** 右侧常驻 AI 面板 */
    private com.swingbuilder.ai.AiPanel aiPanel;

    private final JLabel statusLabel = new JLabel();
    private final JCheckBox snapBox = new JCheckBox("吸附网格", true);
    private final JCheckBox gridBox = new JCheckBox("显示网格", true);

    /** 防抖定时器：null 表示当前没有待执行的生成任务 */
    private javax.swing.Timer generateTimer;

    public DesignerPanel(Project project) {
        this.project = project;
        setLayout(new BorderLayout());

        propertyPanel = new PropertyPanel(canvas);
        palettePanel = new PalettePanel(canvas);

        canvas.setOnChange(() -> {
            updateStatus();
            scheduleGenerate();
        });
        canvas.setOnSelectionChange(propertyPanel::syncFromSelection);

        // 右键菜单
        contextActions = new ContextActionsImpl(canvas, project, this::readExisting);
        contextActions.setAiPanelSupplier(this::getAiPanel);
        canvas.installContextMenu(contextActions);

        // ---------- 左侧：调色板
        JPanel left = new JPanel(new BorderLayout());
        left.setPreferredSize(new Dimension(200, 0));
        left.setMinimumSize(new Dimension(160, 0));
        JLabel paletteTitle = new JLabel("控件");
        paletteTitle.setFont(paletteTitle.getFont().deriveFont(Font.BOLD, 12f));
        paletteTitle.setBorder(BorderFactory.createEmptyBorder(8, 10, 4, 10));
        left.add(paletteTitle, BorderLayout.NORTH);
        left.add(palettePanel, BorderLayout.CENTER);

        // ---------- 中间：画布
        JScrollPane canvasScroll = new JBScrollPane(canvas);
        canvasScroll.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 1, new Color(220, 224, 230)));
        canvasScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        canvasScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);

        JPanel center = new JPanel(new BorderLayout());
        center.add(buildToolbar(), BorderLayout.NORTH);
        center.add(canvasScroll, BorderLayout.CENTER);
        center.add(buildStatusBar(), BorderLayout.SOUTH);

        // ---------- 右侧：属性
        JPanel right = new JPanel(new BorderLayout());
        right.setPreferredSize(new Dimension(260, 0));
        right.setMinimumSize(new Dimension(200, 0));

        // 右侧：顶部固定「界面样式」栏 + 下方标签页（属性 / 字体 / AI）
        aiPanel = new com.swingbuilder.ai.AiPanel(new AiPanelHost(), aiSession);
        right.add(propertyPanel.styleBarComponent(), BorderLayout.NORTH);
        right.add(com.swingbuilder.ai.AiPanel.wrapWithProperties(
                propertyPanel.propertiesPage(),
                propertyPanel.textStylePage(),
                aiPanel), BorderLayout.CENTER);

        JBSplitter s1 = new JBSplitter(false, 0.18f);
        s1.setFirstComponent(left);
        s1.setSecondComponent(center);
        JBSplitter s2 = new JBSplitter(false, 0.78f);
        s2.setFirstComponent(s1);
        s2.setSecondComponent(right);
        add(s2, BorderLayout.CENTER);

        updateStatus();
    }

    // ------------------------------------------------------------- 工具栏

    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 5));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(225, 228, 234)));
        bar.setBackground(new Color(250, 251, 252));

        JButton genBtn = new JButton("生成代码");
        genBtn.addActionListener(e -> doGenerate());
        bar.add(genBtn);

        // AI 助手：独立入口，选中任何控件（或什么都没选）都能打开
        JButton aiBtn = new JButton("AI 助手");
        aiBtn.setToolTipText("用自然语言生成代码，支持 @ 引用其他控件做联动");
        aiBtn.addActionListener(e -> {
            if (contextActions != null) {
                contextActions.aiAssistant(canvas.getSelected());
            }
        });
        bar.add(aiBtn);

        // AI 全文检测：独立按钮，走同一个模型接口
        JButton reviewBtn = new JButton("AI 检测");
        reviewBtn.setToolTipText("让模型检查整个文件的完整性、结构、语法与隐患");
        reviewBtn.addActionListener(e -> {
            if (aiPanel != null) {
                aiPanel.reviewFile();
            }
        });
        bar.add(reviewBtn);

        JButton delBtn = new JButton("删除控件");
        delBtn.addActionListener(e -> deleteSelected());
        bar.add(delBtn);

        bar.add(Box.createHorizontalStrut(8));

        snapBox.setOpaque(false);
        snapBox.addActionListener(e -> canvas.setSnapEnabled(snapBox.isSelected()));
        bar.add(snapBox);

        gridBox.setOpaque(false);
        gridBox.addActionListener(e -> canvas.setGridVisible(gridBox.isSelected()));
        bar.add(gridBox);

        bar.add(Box.createHorizontalStrut(8));
        JButton autoBtn = new JButton("整理布局");
        autoBtn.addActionListener(e -> autoArrange());
        bar.add(autoBtn);

        JButton openBtn = new JButton("打开文件…");
        openBtn.setToolTipText("从磁盘选择设计文件，或把普通 Swing 源码识别为设计文件");
        openBtn.addActionListener(e -> {
            com.intellij.openapi.fileChooser.FileChooserDescriptor desc =
                    new com.intellij.openapi.fileChooser.FileChooserDescriptor(
                            true, false, false, false, false, false);
            desc.setTitle("打开 Swing Builder 设计文件");
            com.intellij.openapi.vfs.VirtualFile f =
                    com.intellij.openapi.fileChooser.FileChooser.chooseFile(
                            desc, project, null);
            if (f == null) {
                return;
            }
            com.swingbuilder.ide.DesignerService svc =
                    com.swingbuilder.ide.DesignerService.getInstance(project);
            if (!svc.tryOpen(f)) {
                int go = com.intellij.openapi.ui.Messages.showYesNoDialog(
                        project,
                        "这个文件里没有设计数据。要把它识别为设计文件吗？",
                        "不是设计文件", "识别它", "取消",
                        com.intellij.openapi.ui.Messages.getQuestionIcon());
                if (go == com.intellij.openapi.ui.Messages.YES) {
                    svc.importAsForm(f);
                }
            }
        });
        bar.add(openBtn);

        JButton reloadBtn = new JButton("重新载入");
        reloadBtn.setToolTipText("从磁盘重新读取设计数据，丢弃内存中的未保存改动");
        reloadBtn.addActionListener(e -> reloadFromFile());
        bar.add(reloadBtn);

        return bar;
    }

    private JComponent buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        bar.setBackground(new Color(250, 251, 252));
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        statusLabel.setForeground(new Color(120, 128, 140));
        bar.add(statusLabel, BorderLayout.WEST);
        return bar;
    }

    private void updateStatus() {
        if (model == null) {
            statusLabel.setText("未绑定文件 —— 请通过 New > Swing 窗体 创建");
            return;
        }
        int count = model.allNodes().size() - 1;
        String sel = canvas.getSelected() == null ? "" : "  |  选中: " + canvas.getSelected().name;
        statusLabel.setText(model.className + "  ·  " + count + " 个控件" + sel
                + "  |  " + (model.dirty ? "未保存" : "已同步"));
    }

    // ------------------------------------------------------------- 操作

    private void deleteSelected() {
        if (model == null || canvas.getSelected() == null) {
            return;
        }
        if (canvas.getSelected() == model.root) {
            Messages.showInfoMessage("根容器不能删除", "Swing Builder");
            return;
        }
        FormModel m = model;
        com.swingbuilder.model.WidgetNode parent = m.parentOf(canvas.getSelected());
        if (parent != null) {
            parent.children.remove(canvas.getSelected());
            canvas.setSelected(null);
            m.dirty = true;
            scheduleGenerate();
            canvas.repaint();
            updateStatus();
        }
    }

    /**
     * 整理布局：让当前选中容器的子控件按它自己的布局管理器排出不重叠的位置。
     * <p>
     * 早期实现会把根容器强行改成 null 布局并纵向堆叠，这会**破坏用户
     * 已经设好的布局**（正是"布局被莫名其妙改掉"的来源之一）。
     * 现在改为尊重现有布局，只做"整理"：null 布局整齐排列，
     * BorderLayout 重新分配区域，GridBag 按列数重排。
     */
    private void autoArrange() {
        if (model == null) {
            return;
        }
        // 优先整理选中容器，没有选中就整理根容器
        com.swingbuilder.model.WidgetNode target = canvas.getSelected();
        if (target == null || !com.swingbuilder.model.WidgetSpec.of(target.type).container) {
            target = model.root;
        }

        String layout = target.layout == null ? "null" : target.layout;
        switch (layout) {
            case "null": {
                int y = 12;
                for (com.swingbuilder.model.WidgetNode c : target.children) {
                    c.x = 16;
                    c.y = y;
                    y += c.h + 10;
                }
                break;
            }
            case "BorderLayout": {
                String[] regions = {"NORTH", "CENTER", "SOUTH", "WEST", "EAST"};
                for (int i = 0; i < target.children.size(); i++) {
                    target.children.get(i).constraint = regions[i % regions.length];
                }
                break;
            }
            case "GridBagLayout": {
                int cols = Math.max(1, target.gridCols);
                for (int i = 0; i < target.children.size(); i++) {
                    com.swingbuilder.model.WidgetNode c = target.children.get(i);
                    c.gridX = i % cols;
                    c.gridY = i / cols;
                }
                break;
            }
            default:
                // FlowLayout / GridLayout / CardLayout / BoxLayout 由布局管理器
                // 自己排位置，无需干预
                break;
        }

        canvas.invalidateLayoutCache();
        canvas.repaint();
        model.dirty = true;
        scheduleGenerate();
    }

    private void scheduleGenerate() {
        if (model == null || targetFile == null) {
            return;
        }
        if (generateTimer != null) {
            generateTimer.stop();
        }
        generateTimer = new javax.swing.Timer(GENERATE_DELAY_MS, e -> {
            generateTimer = null;
            doGenerate();
        });
        generateTimer.setRepeats(false);
        generateTimer.start();
    }

    /** 立即生成并写回（供"识别为设计文件"后补写设计数据用） */
    public void requestGenerate() {
        doGenerate();
    }

    private void doGenerate() {
        if (model == null || targetFile == null) {
            return;
        }
        String existing = readExisting();
        String rebuilt = SourceWriter.rebuild(model, existing);
        if (rebuilt.equals(existing)) {
            model.dirty = false;
            updateStatus();
            return;
        }
        SourceWriter.write(project, targetFile, rebuilt, () -> {
            model.dirty = false;
            updateStatus();
        });
    }

    /** 从磁盘重新载入设计状态，丢弃内存中的改动 */
    private void reloadFromFile() {
        if (targetFile == null) {
            return;
        }
        String text = readExisting();
        FormModel reloaded = com.swingbuilder.codegen.ModelSerializer
                .fromSource(text, targetFile.getNameWithoutExtension());
        if (reloaded == null) {
            Messages.showInfoMessage(project,
                    "该文件不包含 Swing Builder 设计数据，无法重新载入。",
                    "Swing Builder");
            return;
        }
        bindFile(targetFile, reloaded);
        Messages.showInfoMessage(project, "已从文件重新载入设计。", "Swing Builder");
    }

    /**
     * 读取目标文件当前内容。
     * <p>
     * 注意：访问 Document 必须在 read action 内。这个方法会被 EDT 上的
     * 防抖生成、右键菜单等路径调用，不包 read action 会触发
     * "Read access is allowed from inside read-action only"。
     */
    private String readExisting() {
        if (targetFile == null) {
            return "";
        }
        try {
            return com.intellij.openapi.application.ReadAction.compute(() -> {
                com.intellij.openapi.editor.Document doc =
                        FileDocumentManager.getInstance().getDocument(targetFile);
                if (doc != null) {
                    return doc.getText();
                }
                return new String(targetFile.contentsToByteArray(),
                        java.nio.charset.StandardCharsets.UTF_8);
            });
        } catch (Exception e) {
            return "";
        }
    }

    // ------------------------------------------------------------- 绑定

    public void bindFile(VirtualFile file, FormModel m) {
        this.targetFile = file;
        if (contextActions != null) {
            contextActions.setTargetFile(file);
        }
        this.model = m;
        canvas.setModel(m);
        propertyPanel.syncFromSelection();
        // 打开文件后把样式下拉框同步成该文件保存的样式
        propertyPanel.syncStyle();
        updateStatus();
        repaint();
    }

    public void clear() {
        this.targetFile = null;
        this.model = null;
        canvas.setModel(null);
        updateStatus();
    }

    /** 供右键菜单与外部复用的动作实例 */
    public ContextMenuBuilder.Actions newActions() {
        ContextActionsImpl a = new ContextActionsImpl(canvas, project, this::readExisting);
        a.setTargetFile(targetFile);
        a.setAiPanelSupplier(this::getAiPanel);
        return a;
    }

    public FormModel getModel() {
        return model;
    }

    public DesignerCanvas getCanvas() {
        return canvas;
    }

    /** 供外部取 AI 面板（右键菜单可把需求推过去） */
    public com.swingbuilder.ai.AiPanel getAiPanel() {
        return aiPanel;
    }

    /** 内嵌面板与工具窗口 AI 页共享的会话 */
    private final com.swingbuilder.ai.AiSession aiSession =
            new com.swingbuilder.ai.AiSession();

    /** 工具窗口 AI 页使用的那份面板（独立实例） */
    private com.swingbuilder.ai.AiPanel tabAiPanel;

    /**
     * 创建工具窗口 "AI" 页专用的面板。
     * <p>
     * 必须新建实例：Swing 组件只能有一个父容器，
     * 直接把内嵌那份塞进 Content 会让它从右侧竖栏里消失。
     * 两者靠共享 {@link com.swingbuilder.ai.AiSession} 保持同步。
     */
    public com.swingbuilder.ai.AiPanel createSharedAiPanel() {
        if (tabAiPanel == null) {
            tabAiPanel = new com.swingbuilder.ai.AiPanel(new AiPanelHost(), aiSession);
        }
        return tabAiPanel;
    }

    public com.swingbuilder.ai.AiSession getAiSession() {
        return aiSession;
    }

    // ------------------------------------------------------------- AI 面板宿主

    /**
     * AI 面板的宿主实现：面板只管 UI，读写源码与语法检查放在这里。
     */
    private class AiPanelHost implements com.swingbuilder.ai.AiPanel.Host {

        @Override
        public com.swingbuilder.model.FormModel currentModel() {
            return model;
        }

        @Override
        public com.swingbuilder.model.WidgetNode selectedWidget() {
            return canvas.getSelected();
        }

        @Override
        public String currentSource() {
            return readExisting();
        }

        @Override
        public String currentFileName() {
            return targetFile == null ? null : targetFile.getName();
        }

        @Override
        public void apply(String requirement, String code,
                          java.util.List<com.swingbuilder.ai.MultiTargetParser.Part> parts,
                          boolean multi, String targetMethod, String newMethodName,
                          java.util.List<String> targets) {
            if (targetFile == null || model == null) {
                Messages.showErrorDialog(project,
                        "尚未绑定源码文件，无法写入。", "Swing Builder AI");
                return;
            }
            String src = readExisting();
            if (src == null || src.isEmpty()) {
                Messages.showErrorDialog(project,
                        "无法读取文件内容。", "Swing Builder AI");
                return;
            }

            String updated;
            if (multi) {
                // 多控件分散写入
                java.util.Map<String, com.swingbuilder.ai.MultiTargetWriter.Slot> slots =
                        com.swingbuilder.ai.MultiTargetWriter.plan(model, targets, src);
                if (slots.isEmpty()) {
                    Messages.showErrorDialog(project,
                            "没有可写入的目标控件。", "Swing Builder AI");
                    return;
                }
                StringBuilder plan = new StringBuilder();
                for (java.util.Map.Entry<String, com.swingbuilder.ai.MultiTargetWriter.Slot> e
                        : slots.entrySet()) {
                    plan.append("  ").append(e.getKey()).append(" → ")
                            .append(e.getValue().method).append("()")
                            .append(e.getValue().exists ? "（已有方法）" : "（新建）")
                            .append('\n');
                }
                int ok = Messages.showYesNoDialog(project,
                        "将写入以下位置：\n\n" + plan, "Swing Builder AI",
                        "写入", "取消", Messages.getQuestionIcon());
                if (ok != Messages.YES) {
                    return;
                }
                updated = com.swingbuilder.ai.MultiTargetWriter.apply(
                        project, model, slots, parts, src);
                if (updated == null) {
                    return;
                }
            } else {
                // 单控件
                if (targetMethod != null && !targetMethod.isEmpty()) {
                    com.swingbuilder.ai.MethodLocator.Span span =
                            com.swingbuilder.ai.MethodLocator.find(src, targetMethod);
                    if (span == null) {
                        Messages.showErrorDialog(project,
                                "找不到方法 " + targetMethod + "()。", "Swing Builder AI");
                        return;
                    }
                    // 兜底：生成结果和已有代码实质相同，直接跳过，不写入
                    if (com.swingbuilder.ai.MethodLocator.sameBody(
                            span.body, code)) {
                        aiPanel.appendStatus(
                                "生成结果与现有代码一致，未做改动");
                        return;
                    }
                    if (!com.swingbuilder.ai.MethodLocator.isPlaceholder(span.body)) {
                        int ok = Messages.showYesNoDialog(project,
                                "方法 " + targetMethod + "() 里已有代码，"
                                        + "应用会覆盖。是否继续？",
                                "Swing Builder AI", "覆盖", "取消",
                                Messages.getWarningIcon());
                        if (ok != Messages.YES) {
                            return;
                        }
                    }
                    updated = com.swingbuilder.ai.MethodLocator
                            .replaceBody(src, targetMethod, code);
                } else {
                    String nm = newMethodName == null || newMethodName.isEmpty()
                            ? "doAction" : newMethodName;
                    updated = com.swingbuilder.ai.AiCodeFlow
                            .insertHelperMethod(src, nm, code);
                    if (updated == null) {
                        Messages.showErrorDialog(project,
                                "找不到 EVENTS 区段，无法插入新方法。",
                                "Swing Builder AI");
                        return;
                    }
                }
            }

            // 语法检查
            java.util.List<com.swingbuilder.ai.SyntaxChecker.Issue> issues =
                    com.swingbuilder.ai.SyntaxChecker.check(project, updated,
                            targetFile.getName());
            if (!issues.isEmpty()) {
                com.swingbuilder.ai.FixSyntaxDialog dlg =
                        new com.swingbuilder.ai.FixSyntaxDialog(project, updated, issues);
                if (!dlg.showAndGet() || !dlg.isApplied()) {
                    int go = Messages.showYesNoDialog(project,
                            "存在 " + issues.size() + " 处语法问题，仍要写入吗？",
                            "Swing Builder AI", "仍然写入", "取消",
                            Messages.getWarningIcon());
                    if (go != Messages.YES) {
                        return;
                    }
                } else {
                    String fixed = dlg.getFixedSource();
                    if (fixed != null && !fixed.isEmpty()) {
                        updated = fixed;
                    }
                }
            }

            // 写盘
            try {
                final String content = updated;
                com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(
                        project, "AI 写入代码", null, () -> {
                            try {
                                targetFile.setBinaryContent(content.getBytes(
                                        java.nio.charset.StandardCharsets.UTF_8));
                            } catch (Exception ignored) {
                            }
                        });
            } catch (Exception e) {
                Messages.showErrorDialog(project, "写入失败：" + e.getMessage(),
                        "Swing Builder AI");
                return;
            }

            // 重新载入设计数据，保持同步
            try {
                com.swingbuilder.model.FormModel reloaded =
                        com.swingbuilder.codegen.ModelSerializer.fromSource(
                                updated, targetFile.getNameWithoutExtension());
                if (reloaded != null) {
                    bindFile(targetFile, reloaded);
                }
            } catch (Exception ignored) {
            }

            updateStatus();
            canvas.repaint();
            if (aiPanel != null) {
                java.util.List<com.swingbuilder.ai.SyntaxChecker.Issue> left =
                        com.swingbuilder.ai.SyntaxChecker.check(project, updated,
                                targetFile.getName());
                aiPanel.appendStatus(left.isEmpty()
                        ? "已写入并通过语法检查"
                        : "已写入，仍有 " + left.size() + " 处语法问题");
            }
        }
    }
}