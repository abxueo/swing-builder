package com.swingbuilder.ide;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import javax.swing.JComboBox;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/**
 * 新建 Swing 窗体配置对话框。
 */
public class NewFormDialog extends DialogWrapper {

    public static class Result {
        public String className = "MyForm";
        public String packageName = "";
        public String superClass = "JFrame";
        public int width = 800;
        public int height = 600;
        public String title = "My Form";
        public VirtualFile directory;
    }

    private final Result result = new Result();
    private final JBTextField classField = new JBTextField();
    private final JBTextField pkgField = new JBTextField();
    private final JBTextField titleField = new JBTextField();
    private final JComboBox<String> superCombo =
            new JComboBox<>(new String[]{"JFrame", "JDialog", "JPanel"});
    private final JSpinner wSpin = new JSpinner(new SpinnerNumberModel(800, 200, 4000, 10));
    private final JSpinner hSpin = new JSpinner(new SpinnerNumberModel(600, 150, 4000, 10));

    public NewFormDialog(@Nullable Project project, @Nullable VirtualFile dir) {
        super(project, true);
        result.directory = dir;
        setTitle("新建 Swing 窗体");
        classField.setText(guessClassName(dir));
        pkgField.setText(guessPackage(project, dir));
        titleField.setText("My Form");
        init();
    }

    private String guessClassName(VirtualFile dir) {
        String base = "MyForm";
        if (dir == null) {
            return base;
        }
        int i = 1;
        String name = base;
        while (dir.findChild(name + ".java") != null) {
            name = base + (++i);
        }
        return name;
    }

    private String guessPackage(Project project, VirtualFile dir) {
        // 走兼容层：无 Java 支持的 IDE（如 PyCharm）返回空包名而非崩溃
        if (project == null || dir == null) {
            return "";
        }
        return PlatformCompat.guessPackageName(project, dir);
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 4, 4, 4));
        p.setPreferredSize(new Dimension(420, 230));

        int row = 0;
        row = addRow(p, row, "类名", classField);
        row = addRow(p, row, "包名", pkgField);
        row = addRow(p, row, "父类", superCombo);
        row = addRow(p, row, "窗口标题", titleField);
        row = addRow(p, row, "宽度", wSpin);
        row = addRow(p, row, "高度", hSpin);
        return p;
    }

    private int addRow(JPanel p, int row, String label, JComponent comp) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(4, 4, 4, 10);
        JBLabel l = new JBLabel(label);
        l.setPreferredSize(new Dimension(70, 24));
        p.add(l, gc);

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 0, 4, 4);
        p.add(comp, gc);
        return row + 1;
    }

    @Override
    protected void doOKAction() {
        String cn = classField.getText().trim();
        if (!cn.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            com.intellij.openapi.ui.Messages.showErrorDialog(
                    getContentPanel(), "类名必须是合法的 Java 标识符", "Swing Builder");
            return;
        }
        result.className = cn;
        result.packageName = pkgField.getText().trim();
        result.superClass = (String) superCombo.getSelectedItem();
        result.title = titleField.getText().trim();
        result.width = (Integer) wSpin.getValue();
        result.height = (Integer) hSpin.getValue();
        super.doOKAction();
    }

    public Result getResult() {
        return result;
    }
}