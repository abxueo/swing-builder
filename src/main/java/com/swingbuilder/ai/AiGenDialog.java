package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * AI 生成代码对话框：用户描述需求 → 展示生成结果 → 确认应用。
 */
public class AiGenDialog extends DialogWrapper {

    private final Project project;
    private final PromptBuilder.Task task;
    private final AiSettings settings;
    /** 取当前源码全文，用于读方法已有内容 */
    private final java.util.function.Supplier<String> sourceSupplier;

    private JBTextArea requirementArea;
    private JBTextArea resultArea;
    private JBLabel statusLabel;
    private JButton generateBtn;

    private String generatedBody;
    private boolean applied = false;

    public AiGenDialog(@Nullable Project project, PromptBuilder.Task task,
                       java.util.function.Supplier<String> sourceSupplier) {
        super(project, false);
        this.project = project;
        this.task = task;
        this.sourceSupplier = sourceSupplier;
        this.settings = AiSettings.getInstance();
        setTitle("AI 生成代码 — " + task.methodName);
        setOKButtonText("应用到方法");
        init();
    }

    public boolean isApplied() {
        return applied;
    }

    public String getGeneratedBody() {
        return generatedBody;
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel root = new JPanel(new GridBagLayout());
        root.setPreferredSize(new Dimension(660, 560));

        // ---------- 顶部：目标信息
        JBLabel target = new JBLabel("<html>目标方法：<b>" + task.methodName
                + "</b>　控件：<b>" + task.widget.name + "</b> ("
                + task.widget.type + ")</html>");
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(0, 0, 8, 0);
        root.add(target, gc);

        // ---------- 需求输入
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 1;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(0, 0, 4, 0);
        root.add(new JBLabel("你想让这个方法做什么？"), gc);

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = 1;
        gc.anchor = GridBagConstraints.EAST;
        gc.weightx = 1;
        gc.insets = new Insets(0, 0, 4, 0);
        generateBtn = new JButton("生成");
        generateBtn.addActionListener(e -> doGenerate());
        JPanel btnWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        btnWrap.add(generateBtn);
        root.add(btnWrap, gc);

        requirementArea = new JBTextArea(4, 60);
        requirementArea.setLineWrap(true);
        requirementArea.setWrapStyleWord(true);
        requirementArea.setText("");
        requirementArea.getEmptyText().setText(
                "例如：读取 nameField 的内容，校验不能为空，"
                        + "为空时弹窗提示，否则写入 users 表并刷新表格");
        JBScrollPane reqScroll = new JBScrollPane(requirementArea);
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 2;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 10, 0);
        root.add(reqScroll, gc);

        // ---------- 生成结果
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 3;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(0, 0, 4, 0);
        root.add(new JBLabel("生成结果（可直接编辑后再应用）"), gc);

        resultArea = new JBTextArea();
        resultArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        resultArea.setLineWrap(false);
        resultArea.setText("");
        JBScrollPane resScroll = new JBScrollPane(resultArea);
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 4;
        gc.gridwidth = 2;
        gc.weightx = 1;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        gc.insets = new Insets(0, 0, 8, 0);
        root.add(resScroll, gc);

        // ---------- 状态
        statusLabel = new JBLabel(" ");
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 5;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        root.add(statusLabel, gc);

        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口，请先到 设置 → 工具 → Swing Builder AI 填写 API Key",
                    new Color(200, 70, 70));
            generateBtn.setEnabled(false);
        }

        return root;
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(text);
        statusLabel.setForeground(color);
    }

    // ------------------------------------------------------------ 生成

    private void doGenerate() {
        String req = requirementArea.getText().trim();
        if (req.isEmpty()) {
            setStatus("请先描述你想要的逻辑", new Color(200, 70, 70));
            return;
        }
        if (!settings.isConfigured()) {
            setStatus("尚未配置 AI 接口", new Color(200, 70, 70));
            return;
        }

        generateBtn.setEnabled(false);
        setStatus("正在请求模型…", new Color(120, 128, 140));

        task.requirement = req;
        // 用磁盘上的真实内容作为"当前方法体"，让模型知道已有什么
        String src = currentSource();
        if (!src.isEmpty()) {
            MethodLocator.Span span = MethodLocator.find(src, task.methodName);
            if (span != null) {
                task.currentBody = span.body;
            }
        }

        new Thread(() -> {
            AiClient client = new AiClient(settings);
            java.util.List<AiClient.Message> msgs = new java.util.ArrayList<>();
            msgs.add(AiClient.Message.system(PromptBuilder.systemPrompt()));
            msgs.add(AiClient.Message.user(PromptBuilder.userPrompt(task)));
            AiClient.Result r = client.chat(msgs);

            SwingUtilities.invokeLater(() -> {
                generateBtn.setEnabled(true);
                if (!r.ok) {
                    setStatus("生成失败", new Color(200, 70, 70));
                    resultArea.setText("// 生成失败：\n// " + r.error.replace("\n", "\n// "));
                    return;
                }
                String code = PromptBuilder.cleanCode(r.content);
                // 剥掉模型可能带的方法外壳，只留方法体
                code = stripWrapperIfAny(code);
                generatedBody = code;
                resultArea.setText(code);
                resultArea.setCaretPosition(0);
                setStatus("生成完成，共 " + code.split("\\R").length
                        + " 行。确认无误后点「应用到方法」。", new Color(60, 140, 80));
            });
        }, "SwingBuilder-AI-Gen").start();
    }

    private String currentSource() {
        if (sourceSupplier == null) {
            return "";
        }
        try {
            String s = sourceSupplier.get();
            return s == null ? "" : s;
        } catch (Throwable t) {
            return "";
        }
    }

    /** 模型偶尔会把整个方法返回，这里剥掉外壳 */
    private String stripWrapperIfAny(String code) {
        if (code == null) {
            return "";
        }
        String s = code.trim();
        // 含方法签名则提取大括号内部
        if (s.contains("{" ) && s.contains("}")
                && java.util.regex.Pattern.compile(
                "^\\s*(?:public|private|protected|static|final)?\\s*"
                        + "(?:void|[\\w<>\\[\\]]+)\\s+" + java.util.regex.Pattern
                        .quote(task.methodName) + "\\s*\\(")
                .matcher(s).find()) {
            int open = s.indexOf('{');
            int close = s.lastIndexOf('}');
            if (open >= 0 && close > open) {
                s = s.substring(open + 1, close).trim();
            }
        }
        return s;
    }

    @Override
    protected void doOKAction() {
        String body = resultArea.getText().trim();
        if (body.isEmpty()) {
            setStatus("没有可应用的代码，请先生成", new Color(200, 70, 70));
            return;
        }
        generatedBody = body;
        applied = true;
        super.doOKAction();
    }
}