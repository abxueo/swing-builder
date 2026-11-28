package com.swingbuilder.ai;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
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
import java.util.List;

/**
 * 语法错误提示与 AI 修复。
 * <p>
 * 检出错误后不偷偷改代码，而是把错误列出来，让用户决定：
 * <ul>
 *   <li>让 AI 修复 —— 把错误和全文发给模型重写</li>
 *   <li>手动编辑 —— 直接在下面的文本框里改</li>
 *   <li>忽略 —— 保留现状，可能是误报（如缺依赖）</li>
 * </ul>
 */
public class FixSyntaxDialog extends DialogWrapper {

    private final Project project;
    private final List<SyntaxChecker.Issue> issues;
    private final AiSettings settings;

    private JBTextArea sourceArea;
    private JBLabel statusLabel;
    private String fixedSource;
    private boolean applied = false;

    public FixSyntaxDialog(@Nullable Project project, String source,
                           List<SyntaxChecker.Issue> issues) {
        super(project, false);
        this.project = project;
        this.issues = issues;
        this.settings = AiSettings.getInstance();
        setTitle("语法检查发现问题（" + issues.size() + " 处）");
        setOKButtonText("应用修复结果");
        init();
        sourceArea.setText(source);
    }

    public boolean isApplied() {
        return applied;
    }

    public String getFixedSource() {
        return fixedSource;
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setPreferredSize(new Dimension(760, 600));

        // 顶部：错误清单
        StringBuilder sb = new StringBuilder("<html><body style='width:700px'>");
        sb.append("<b>发现 ").append(issues.size()).append(" 处语法问题：</b><br>");
        int shown = 0;
        for (SyntaxChecker.Issue it : issues) {
            if (shown++ >= 8) {
                sb.append("…还有 ").append(issues.size() - 8).append(" 处");
                break;
            }
            sb.append("· ").append(escape(it.toString())).append("<br>");
        }
        sb.append("</body></html>");
        JBLabel head = new JBLabel(sb.toString());
        root.add(head, BorderLayout.NORTH);

        // 中间：可编辑的源码
        sourceArea = new JBTextArea();
        sourceArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        sourceArea.setLineWrap(false);
        root.add(new JBScrollPane(sourceArea), BorderLayout.CENTER);

        // 底部：操作按钮 + 状态
        JPanel bottom = new JPanel(new BorderLayout(0, 6));

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JButton aiFixBtn = new JButton("让 AI 修复");
        aiFixBtn.addActionListener(e -> aiFix());
        btns.add(aiFixBtn);
        if (!settings.isConfigured()) {
            aiFixBtn.setEnabled(false);
            aiFixBtn.setToolTipText("需要先在设置里配置 AI 接口");
        }

        statusLabel = new JBLabel("可以直接在下方编辑，或让 AI 自动修复");
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.PLAIN, 11f));
        statusLabel.setForeground(new Color(120, 128, 140));

        bottom.add(btns, BorderLayout.NORTH);
        bottom.add(statusLabel, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        return root;
    }

    private String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------ AI 修复

    private void aiFix() {
        if (!settings.isConfigured()) {
            statusLabel.setText("尚未配置 AI 接口");
            statusLabel.setForeground(new Color(200, 70, 70));
            return;
        }
        String src = sourceArea.getText();
        statusLabel.setText("正在请求模型修复…");
        statusLabel.setForeground(new Color(120, 128, 140));

        java.util.List<String> errTexts = new java.util.ArrayList<>();
        for (SyntaxChecker.Issue it : issues) {
            errTexts.add(it.toString());
        }

        new Thread(() -> {
            AiClient client = new AiClient(settings);
            java.util.List<AiClient.Message> msgs = new java.util.ArrayList<>();
            msgs.add(AiClient.Message.system(PromptBuilder.repairSystemPrompt()));
            msgs.add(AiClient.Message.user(
                    PromptBuilder.repairUserPrompt(src, errTexts)));
            AiClient.Result r = client.chat(msgs);

            SwingUtilities.invokeLater(() -> {
                if (!r.ok) {
                    statusLabel.setText("修复失败：" + firstLine(r.error));
                    statusLabel.setForeground(new Color(200, 70, 70));
                    return;
                }
                String newSrc = PromptBuilder.cleanCode(r.content);
                if (newSrc.isEmpty()) {
                    statusLabel.setText("模型没有返回内容");
                    statusLabel.setForeground(new Color(200, 70, 70));
                    return;
                }

                // 复检：修复后还有没有错误
                List<SyntaxChecker.Issue> after =
                        SyntaxChecker.check(project, newSrc, "Fixed.java");
                sourceArea.setText(newSrc);
                sourceArea.setCaretPosition(0);
                if (after.isEmpty()) {
                    statusLabel.setText("修复完成，语法检查已通过。点下方按钮应用。");
                    statusLabel.setForeground(new Color(60, 140, 80));
                } else {
                    statusLabel.setText("已修复部分问题，仍有 " + after.size()
                            + " 处（可能涉及缺失的类或方法，需手工处理）");
                    statusLabel.setForeground(new Color(190, 130, 40));
                }
            });
        }, "SwingBuilder-AI-Fix").start();
    }

    private String firstLine(String s) {
        if (s == null) {
            return "";
        }
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    @Override
    protected void doOKAction() {
        fixedSource = sourceArea.getText();
        applied = true;
        super.doOKAction();
    }
}