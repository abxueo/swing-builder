package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import org.jetbrains.annotations.Nullable;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 助手对话框（独立入口）。
 * <p>
 * 与旧的 {@link AiGenDialog} 的区别：
 * <ul>
 *   <li>不需要控件已创建事件 —— 目标可以是"新建辅助方法"</li>
 *   <li>需求输入框支持 {@code @控件名}，输入 @ 弹出控件列表补全</li>
 *   <li>被 @ 的控件会带完整信息进提示词，用于多控件联动</li>
 *   <li>可以自由选择目标：已有事件方法 / 新建方法</li>
 * </ul>
 */
public class AiAssistantDialog extends DialogWrapper {

    private final Project project;
    private final FormModel model;
    private final WidgetNode anchorWidget;
    private final AiSettings settings;
    private final java.util.function.Supplier<String> sourceSupplier;

    /** 返回的生成结果 */
    private String generatedCode;
    private boolean applied = false;
    /** 用户选择的目标方法名；为空表示新建方法 */
    private String targetMethod;
    /** 新建模式下用户填的方法名 */
    private String newMethodName;

    // UI
    private JBTextArea requirementArea;
    private JBTextArea resultArea;
    private JBTextArea contextArea;
    private JBLabel statusLabel;
    private JButton generateBtn;
    private javax.swing.JComboBox<String> targetCombo;
    private com.intellij.ui.components.JBTextField methodNameField;

    /** @ 补全弹窗 */
    private JPopupMenu mentionPopup;
    private JList<String> mentionList;
    private DefaultListModel<String> mentionModel;
    private int mentionStart = -1;

    public AiAssistantDialog(@Nullable Project project, FormModel model,
                             WidgetNode anchorWidget,
                             java.util.function.Supplier<String> sourceSupplier) {
        super(project, false);
        this.project = project;
        this.model = model;
        this.anchorWidget = anchorWidget;
        this.sourceSupplier = sourceSupplier;
        this.settings = AiSettings.getInstance();
        setTitle("AI 助手" + (anchorWidget == null ? "" : " — " + anchorWidget.name));
        setOKButtonText("应用");
        init();
    }

    public boolean isApplied() {
        return applied;
    }

    public String getGeneratedCode() {
        return generatedCode;
    }

    public String getTargetMethod() {
        return targetMethod;
    }

    public String getNewMethodName() {
        return newMethodName;
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel root = new JPanel(new GridBagLayout());
        root.setPreferredSize(new Dimension(720, 620));
        int row = 0;

        // ---------- 目标选择
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(0, 0, 4, 8);
        root.add(new JBLabel("目标是："), gc);

        List<String> targets = new ArrayList<>();
        List<String> targetKeys = new ArrayList<>();
        if (anchorWidget != null) {
            // 已有事件方法
            for (String ev : anchorWidget.events) {
                targets.add("已有事件方法  " + ev + "()");
                targetKeys.add(ev);
            }
        }
        targets.add("新建一个辅助方法（由你命名）");
        targetKeys.add("__NEW__");

        targetCombo = new javax.swing.JComboBox<>(targets.toArray(new String[0]));
        targetCombo.addActionListener(e -> onTargetChanged(targetKeys));
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 4, 0);
        root.add(targetCombo, gc);

        // ---------- 新方法名（仅新建模式显示）
        JLabel nameLabel = new JBLabel("方法名：");
        methodNameField = new com.intellij.ui.components.JBTextField();
        methodNameField.setText(suggestNewName());
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(0, 0, 6, 8);
        root.add(nameLabel, gc);
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 6, 0);
        root.add(methodNameField, gc);
        nameLabel.setVisible(false);
        methodNameField.setVisible(false);

        // ---------- 需求输入（带 @ 补全）
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 4, 0);
        JPanel reqHead = new JPanel(new BorderLayout());
        reqHead.add(new JBLabel("你想做什么？（输入 @ 可引用控件）"), BorderLayout.WEST);
        generateBtn = new JButton("生成");
        generateBtn.addActionListener(e -> doGenerate());
        JPanel genWrap = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 0));
        genWrap.add(generateBtn);
        reqHead.add(genWrap, BorderLayout.EAST);
        root.add(reqHead, gc);

        requirementArea = new JBTextArea(4, 60);
        requirementArea.setLineWrap(true);
        requirementArea.setWrapStyleWord(true);
        requirementArea.getEmptyText().setText(
                "例如：点击 @loginButton 时，校验 @nameField 不为空，"
                        + "然后加到 @userList 里");
        installMentionCompletion();
        JBScrollPane reqScroll = new JBScrollPane(requirementArea);
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 8, 0);
        root.add(reqScroll, gc);

        // ---------- 引用预览
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 2, 0);
        root.add(new JBLabel("将带给模型的信息："), gc);

        contextArea = new JBTextArea(4, 60);
        contextArea.setEditable(false);
        contextArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        contextArea.setBackground(new Color(248, 249, 251));
        contextArea.setBorder(BorderFactory.createLineBorder(new Color(220, 224, 230)));
        JBScrollPane ctxScroll = new JBScrollPane(contextArea);
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 8, 0);
        root.add(ctxScroll, gc);

        // ---------- 生成结果
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(0, 0, 4, 0);
        root.add(new JBLabel("生成结果（可编辑后再应用）"), gc);

        resultArea = new JBTextArea();
        resultArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JBScrollPane resScroll = new JBScrollPane(resultArea);
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 6, 0);
        root.add(resScroll, gc);

        // ---------- 状态
        statusLabel = new JBLabel(" ");
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        root.add(statusLabel, gc);

        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口，请到 设置 → 工具 → Swing Builder AI 填写 API Key",
                    new Color(200, 70, 70));
            generateBtn.setEnabled(false);
        }

        updateContextPreview();
        return root;
    }

    // ------------------------------------------------------ @ 补全

    /** 安装 @ 补全：输入 @ 时弹控件列表，上下键选择、回车/Tab 确认 */
    private void installMentionCompletion() {
        mentionModel = new DefaultListModel<>();
        mentionList = new JList<>(mentionModel);
        mentionList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        mentionList.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        mentionList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 1) {
                    insertMention();
                }
            }
        });

        mentionPopup = new JPopupMenu();
        mentionPopup.setFocusable(false);
        JScrollPane sp = new JScrollPane(mentionList);
        sp.setPreferredSize(new Dimension(240, 150));
        sp.setBorder(null);
        mentionPopup.add(sp);

        requirementArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (mentionPopup.isVisible()) {
                    if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                        int i = mentionList.getSelectedIndex();
                        if (i < mentionModel.size() - 1) {
                            mentionList.setSelectedIndex(i + 1);
                        }
                        e.consume();
                        return;
                    }
                    if (e.getKeyCode() == KeyEvent.VK_UP) {
                        int i = mentionList.getSelectedIndex();
                        if (i > 0) {
                            mentionList.setSelectedIndex(i - 1);
                        }
                        e.consume();
                        return;
                    }
                    if (e.getKeyCode() == KeyEvent.VK_ENTER
                            || e.getKeyCode() == KeyEvent.VK_TAB) {
                        insertMention();
                        e.consume();
                        return;
                    }
                    if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                        mentionPopup.setVisible(false);
                        e.consume();
                        return;
                    }
                }
            }
        });

        requirementArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(() -> {
                    refreshMentionPopup();
                    updateContextPreview();
                });
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                SwingUtilities.invokeLater(() -> {
                    refreshMentionPopup();
                    updateContextPreview();
                });
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateContextPreview();
            }
        });
    }

    /** 根据光标前后的文本决定是否弹出补全 */
    private void refreshMentionPopup() {
        String text = requirementArea.getText();
        int caret = requirementArea.getCaretPosition();
        String prefix = WidgetMentions.mentionPrefixAt(text, caret);

        if (prefix == null) {
            mentionPopup.setVisible(false);
            mentionStart = -1;
            return;
        }

        String typed = prefix.substring(1).toLowerCase();
        mentionModel.clear();
        if (model != null) {
            for (WidgetNode n : model.allNodes()) {
                if (n == model.root && model.root.children.isEmpty()) {
                    continue;
                }
                if (n.name.toLowerCase().startsWith(typed)) {
                    mentionModel.addElement(n.name);
                }
            }
        }
        if (mentionModel.isEmpty()) {
            mentionPopup.setVisible(false);
            mentionStart = -1;
            return;
        }

        mentionStart = caret - prefix.length();
        mentionList.setSelectedIndex(0);
        if (!mentionPopup.isVisible()) {
            mentionPopup.show(requirementArea, 8, requirementArea.getHeight() - 4);
        }
        mentionPopup.pack();
    }

    /** 把选中的控件名插入到 @ 后面 */
    private void insertMention() {
        String sel = mentionList.getSelectedValue();
        if (sel == null || mentionStart < 0) {
            mentionPopup.setVisible(false);
            return;
        }
        String text = requirementArea.getText();
        int caret = requirementArea.getCaretPosition();
        String newText = text.substring(0, mentionStart) + "@" + sel + " "
                + text.substring(caret);
        requirementArea.setText(newText);
        requirementArea.setCaretPosition(mentionStart + sel.length() + 2);
        mentionPopup.setVisible(false);
        mentionStart = -1;
        updateContextPreview();
    }

    // ------------------------------------------------------ 上下文预览

    /** 实时显示"当前会带给模型的控件信息"，让用户知道 @ 有没有生效 */
    private void updateContextPreview() {
        if (contextArea == null) {
            return;
        }
        String req = requirementArea.getText();
        List<String> names = WidgetMentions.names(req, model);
        StringBuilder sb = new StringBuilder();
        sb.append("目标：");
        if (anchorWidget != null) {
            sb.append(anchorWidget.type).append(' ').append(anchorWidget.name);
            if (anchorWidget.text != null && !anchorWidget.text.isEmpty()) {
                sb.append("（“").append(anchorWidget.text).append("”）");
            }
        }
        sb.append('\n');

        if (names.isEmpty()) {
            sb.append("引用：尚未用 @ 指定其他控件\n");
        } else {
            sb.append("引用：");
            for (int i = 0; i < names.size(); i++) {
                if (i > 0) {
                    sb.append("、");
                }
                WidgetNode n = model == null ? null : model.findByName(names.get(i));
                sb.append(n == null ? names.get(i) : n.type + " " + n.name);
            }
            sb.append('\n');
        }
        contextArea.setText(sb.toString());
        contextArea.setCaretPosition(0);
    }

    // ------------------------------------------------------ 目标切换

    private void onTargetChanged(List<String> keys) {
        int idx = targetCombo.getSelectedIndex();
        boolean isNew = idx < 0 || "__NEW__".equals(keys.get(idx));
        methodNameField.setVisible(isNew);
        // 方法名标签也要一起显示/隐藏
        java.awt.Container parent = methodNameField.getParent();
        if (parent != null) {
            for (java.awt.Component c : parent.getComponents()) {
                if (c instanceof JLabel && ((JLabel) c).getText() != null
                        && ((JLabel) c).getText().startsWith("方法名")) {
                    c.setVisible(isNew);
                }
            }
            parent.revalidate();
            parent.repaint();
        }
    }

    private String suggestNewName() {
        if (anchorWidget == null) {
            return "doAction";
        }
        String n = anchorWidget.name;
        return "handle" + Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    // ------------------------------------------------------ 生成

    private void doGenerate() {
        String req = requirementArea.getText().trim();
        if (req.isEmpty()) {
            setStatus("请先描述你想做什么", new Color(200, 70, 70));
            return;
        }
        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口", new Color(200, 70, 70));
            return;
        }

        int idx = targetCombo.getSelectedIndex();
        String targetText = idx < 0 ? "" : (String) targetCombo.getItemAt(idx);
        boolean isNew = targetText.startsWith("新建");
        if (!isNew) {
            // 从"已有事件方法  xxx()"里取方法名
            int p = targetText.indexOf("  ");
            String m = targetText.substring(p + 2).trim();
            if (m.endsWith("()")) {
                m = m.substring(0, m.length() - 2);
            }
            targetMethod = m;
            newMethodName = null;
        } else {
            String nm = methodNameField.getText().trim();
            if (nm.isEmpty() || !nm.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
                setStatus("方法名不合法，请填写合法的 Java 标识符", new Color(200, 70, 70));
                return;
            }
            targetMethod = null;
            newMethodName = nm;
        }

        generateBtn.setEnabled(false);
        setStatus("正在请求模型…", new Color(120, 128, 140));

        // 组装任务
        PromptBuilder.Task task = new PromptBuilder.Task();
        task.model = model;
        task.widget = anchorWidget == null ? model.root : anchorWidget;
        task.requirement = req;
        task.mentionedWatts = WidgetMentions.names(req, model);
        task.newMethodMode = isNew;
        task.suggestedMethodName = isNew ? newMethodName
                : (targetMethod == null ? "doAction" : targetMethod);
        task.otherWidgets = collectWidgets();
        // 已有方法时带上传入当前方法体
        if (!isNew) {
            String src = sourceSupplier == null ? "" : sourceSupplier.get();
            if (src != null && !src.isEmpty()) {
                MethodLocator.Span span = MethodLocator.find(src, targetMethod);
                task.currentBody = span == null ? "" : span.body;
            }
        }
        task.methodName = task.suggestedMethodName;
        // 已有方法时先让模型判断是否已经满足，避免覆盖出重复逻辑
        task.askSatisfied = !isNew;

        new Thread(() -> {
            AiClient client = new AiClient(settings);
            List<AiClient.Message> msgs = new ArrayList<>();
            msgs.add(AiClient.Message.system(PromptBuilder.systemPrompt()));
            msgs.add(AiClient.Message.user(PromptBuilder.userPrompt(task)));
            AiClient.Result r = client.chat(msgs);

            SwingUtilities.invokeLater(() -> {
                generateBtn.setEnabled(true);
                if (!r.ok) {
                    setStatus("生成失败", new Color(200, 70, 70));
                    resultArea.setText("// 生成失败：\n// "
                            + r.error.replace("\n", "\n// "));
                    return;
                }
                String code = PromptBuilder.cleanCode(r.content);
                if (PromptBuilder.isNoChange(code)) {
                    generatedCode = null;
                    String msg = "现有实现已满足这条需求，无需改动。\n\n"
                            + "若效果不对，可把需求写得更具体后重试，"
                            + "或直接在下方自己编辑代码。";
                    resultArea.setText(msg);
                    resultArea.setCaretPosition(0);
                    setStatus("已有代码已满足需求，未做改动",
                            new Color(60, 140, 80));
                    return;
                }
                generatedCode = code;
                resultArea.setText(code);
                resultArea.setCaretPosition(0);
                setStatus("生成完成，共 " + code.split("\\R").length
                        + " 行。确认后点「应用」。", new Color(60, 140, 80));
            });
        }, "SwingBuilder-AI-Assistant").start();
    }

    private List<String> collectWidgets() {
        List<String> out = new ArrayList<>();
        if (model == null) {
            return out;
        }
        int c = 0;
        for (WidgetNode n : model.allNodes()) {
            if (n == model.root || n == anchorWidget) {
                continue;
            }
            if (c++ >= 20) {
                break;
            }
            out.add(n.type + " " + n.name
                    + (n.text == null || n.text.isEmpty() ? "" : "  // " + n.text));
        }
        return out;
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(text);
        statusLabel.setForeground(color);
    }

    @Override
    protected void doOKAction() {
        String body = resultArea.getText().trim();
        if (body.isEmpty()) {
            setStatus("没有可应用的代码，请先生成", new Color(200, 70, 70));
            return;
        }
        generatedCode = body;
        applied = true;
        super.doOKAction();
    }
}