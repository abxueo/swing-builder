package com.swingbuilder.ai;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.Nullable;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;

/**
 * AI 接口设置页：设置 → 工具 → Swing Builder AI
 */
public class AiConfigurable implements Configurable {

    private JBTextField baseUrlField;
    private JBTextField modelField;
    private JPasswordField apiKeyField;
    private JBTextField timeoutField;
    private JBCheckBox autoCheckBox;
    private JBTextField temperatureField;
    private JPanel panel;

    @Override
    public @Nls(capitalization = Nls.Capitalization.Title) String getDisplayName() {
        return "Swing Builder AI";
    }

    @Override
    public @Nullable JComponent createComponent() {
        baseUrlField = new JBTextField();
        modelField = new JBTextField();
        apiKeyField = new JPasswordField();
        timeoutField = new JBTextField();
        autoCheckBox = new JBCheckBox("生成后自动检查语法");
        temperatureField = new JBTextField();

        baseUrlField.getEmptyText().setText(AiSettings.BASE_URL_HINT);
        modelField.getEmptyText().setText(AiSettings.MODEL_HINT);

        JButton testBtn = new JButton("测试连接");
        testBtn.addActionListener(e -> testConnection());
        JPanel testRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        testRow.add(testBtn);

        panel = FormBuilder.createFormBuilder()
                .addLabeledComponent(new JBLabel("接口地址："), baseUrlField, 1, false)
                .addComponentToRightColumn(hint("任何 OpenAI 兼容服务的 Base URL（通常以 /v1 结尾），"
                        + "不需要带 /chat/completions"))
                .addVerticalGap(6)
                .addLabeledComponent(new JBLabel("模型名称："), modelField, 1, false)
                .addVerticalGap(6)
                .addLabeledComponent(new JBLabel("API Key："), apiKeyField, 1, false)
                .addComponentToRightColumn(hint("只保存在本机 IDEA 配置目录，不会上传或共享"))
                .addVerticalGap(6)
                .addLabeledComponent(new JBLabel("超时（秒）："), timeoutField, 1, false)
                .addVerticalGap(6)
                .addLabeledComponent(new JBLabel("温度："), temperatureField, 1, false)
                .addComponentToRightColumn(hint("0~2，越低越稳定。写代码建议 0.1~0.3"))
                .addVerticalGap(6)
                .addComponent(autoCheckBox)
                .addVerticalGap(10)
                .addComponent(testRow)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();

        panel.setPreferredSize(new Dimension(560, 320));
        panel.setBorder(JBUI.Borders.empty(10));
        reset();
        return panel;
    }

    private JBLabel hint(String text) {
        JBLabel l = new JBLabel(text);
        l.setForeground(javax.swing.UIManager.getColor("Label.disabledForeground"));
        l.setFont(l.getFont().deriveFont(java.awt.Font.PLAIN, 11f));
        l.setBorder(JBUI.Borders.emptyLeft(0));
        return l;
    }

    @Override
    public boolean isModified() {
        AiSettings s = AiSettings.getInstance();
        return !baseUrlField.getText().trim().equals(s.getBaseUrl())
                || !modelField.getText().trim().equals(s.getModel())
                || !new String(apiKeyField.getPassword()).trim().equals(s.getApiKey())
                || !timeoutField.getText().trim().equals(String.valueOf(s.getTimeoutSeconds()))
                || autoCheckBox.isSelected() != s.isAutoCheckSyntax()
                || !temperatureField.getText().trim().equals(formatTemp(s.getTemperature()));
    }

    @Override
    public void apply() {
        AiSettings s = AiSettings.getInstance();
        s.setBaseUrl(baseUrlField.getText());
        s.setModel(modelField.getText());
        s.setApiKey(new String(apiKeyField.getPassword()));
        s.setAutoCheckSyntax(autoCheckBox.isSelected());
        try {
            s.setTimeoutSeconds(Integer.parseInt(timeoutField.getText().trim()));
        } catch (NumberFormatException ignored) {
            s.setTimeoutSeconds(120);
        }
        try {
            s.setTemperature(Double.parseDouble(temperatureField.getText().trim()));
        } catch (NumberFormatException ignored) {
            s.setTemperature(0.2);
        }
    }

    @Override
    public void reset() {
        AiSettings s = AiSettings.getInstance();
        baseUrlField.setText(s.getBaseUrl());
        modelField.setText(s.getModel());
        apiKeyField.setText(s.getApiKey());
        timeoutField.setText(String.valueOf(s.getTimeoutSeconds()));
        autoCheckBox.setSelected(s.isAutoCheckSyntax());
        temperatureField.setText(formatTemp(s.getTemperature()));
    }

    private String formatTemp(double t) {
        return t == Math.rint(t) ? String.valueOf((long) t) : String.valueOf(t);
    }

    @Override
    public void disposeUIResources() {
        panel = null;
    }

    // ------------------------------------------------------------ 测试连接

    private void testConnection() {
        // 用当前界面上填的值测，而不是已保存的值，方便先试后存
        AiSettings s = AiSettings.getInstance();
        AiSettings probe = new AiSettings();
        probe.setBaseUrl(baseUrlField.getText());
        probe.setModel(modelField.getText());
        probe.setApiKey(new String(apiKeyField.getPassword()));
        try {
            probe.setTimeoutSeconds(Integer.parseInt(timeoutField.getText().trim()));
        } catch (NumberFormatException ignored) {
            probe.setTimeoutSeconds(s.getTimeoutSeconds());
        }

        ProgressManager.getInstance().run(new Task.Backgroundable(null, "测试 AI 连接", false) {
            @Override
            public void run(ProgressIndicator indicator) {
                indicator.setIndeterminate(true);
                indicator.setText("正在连接 " + probe.getBaseUrl() + " …");
                AiClient.Result r = new AiClient(probe).testConnection();
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (r.ok) {
                        String preview = r.content == null ? "" : r.content.trim();
                        if (preview.length() > 80) {
                            preview = preview.substring(0, 80) + "…";
                        }
                        Messages.showInfoMessage("连接成功。\n\n模型回复：" + preview,
                                "Swing Builder AI");
                    } else {
                        Messages.showErrorDialog("连接失败。\n\n" + r.error,
                                "Swing Builder AI");
                    }
                });
            }
        });
    }
}