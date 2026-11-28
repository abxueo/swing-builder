package com.swingbuilder.ide;

import com.swingbuilder.model.WidgetNode;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/**
 * 布局参数编辑对话框。
 * 按容器当前布局显示对应的参数项：
 * GridLayout 行列数、BoxLayout 方向、FlowLayout 对齐、GridBag 列数。
 */
class LayoutParamsDialog extends DialogWrapper {

    private final WidgetNode node;
    private final Runnable onApply;
    private final JPanel body = new JPanel(new GridBagLayout());
    private int row = 0;

    private JSpinner rowsSpin;
    private JSpinner colsSpin;
    private JComboBox<String> axisCombo;
    private JComboBox<String> alignCombo;

    LayoutParamsDialog(@Nullable Project project, @NotNull WidgetNode node,
                       @Nullable Runnable onApply) {
        super(project, false);
        this.node = node;
        this.onApply = onApply;
        setTitle("布局参数 — " + node.name + "  [" + node.layout + "]");
        init();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        body.setPreferredSize(new Dimension(340, 180));
        String layout = node.layout == null ? "null" : node.layout;

        switch (layout) {
            case "GridLayout": {
                rowsSpin = new JSpinner(new SpinnerNumberModel(
                        Math.max(1, node.gridRows), 1, 50, 1));
                colsSpin = new JSpinner(new SpinnerNumberModel(
                        Math.max(1, node.gridCols), 1, 50, 1));
                addRow("行数", rowsSpin);
                addRow("列数", colsSpin);
                addHint("提示：行×列应能容纳全部子控件，否则会继续扩张。");
                break;
            }
            case "BoxLayout": {
                axisCombo = new JComboBox<>(new String[]{"纵向 Y_AXIS", "横向 X_AXIS"});
                axisCombo.setSelectedIndex("X".equals(node.boxAxis) ? 1 : 0);
                addRow("排列方向", axisCombo);
                addHint("提示：纵向排列时控件按顺序从上往下堆叠。");
                break;
            }
            case "FlowLayout": {
                alignCombo = new JComboBox<>(new String[]{"居中", "左对齐", "右对齐"});
                alignCombo.setSelectedIndex(
                        "left".equals(node.flowAlign) ? 1
                                : "right".equals(node.flowAlign) ? 2 : 0);
                addRow("对齐方式", alignCombo);
                addHint("提示：FlowLayout 会自动换行，适合工具按钮条。");
                break;
            }
            case "GridBagLayout": {
                colsSpin = new JSpinner(new SpinnerNumberModel(
                        Math.max(1, node.gridCols), 1, 50, 1));
                addRow("每行列数", colsSpin);
                addHint("提示：点「整理子控件」会按此列数重新排布。");
                break;
            }
            case "BorderLayout":
                addHint("BorderLayout 的每个区域只能放一个控件。\n"
                        + "用右键「整理子控件」自动分配区域。");
                break;
            case "CardLayout":
                addHint("CardLayout 一次只显示一个卡片，\n"
                        + "代码里通过 show(容器, 卡片名) 切换。");
                break;
            default:
                addHint("当前是 null（绝对）布局，没有布局参数。\n"
                        + "位置和尺寸直接在属性面板里改。");
                break;
        }
        return body;
    }

    private void addRow(String label, JComponent comp) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(6, 8, 6, 10);
        JBLabel l = new JBLabel(label);
        l.setPreferredSize(new Dimension(80, 24));
        body.add(l, gc);

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(6, 0, 6, 8);
        body.add(comp, gc);
    }

    private void addHint(String text) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.NORTHWEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(10, 8, 6, 8);
        JBLabel hint = new JBLabel("<html><body style='width:300px'>"
                + text.replace("\n", "<br>") + "</body></html>");
        hint.setForeground(new java.awt.Color(120, 128, 140));
        body.add(hint, gc);

        // 占位，让内容靠上
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        body.add(new JPanel() {
            private static final long serialVersionUID = 1L;

            {
                setOpaque(false);
            }
        }, gc);
    }

    @Override
    protected void doOKAction() {
        if (rowsSpin != null) {
            node.gridRows = (Integer) rowsSpin.getValue();
        }
        if (colsSpin != null) {
            node.gridCols = (Integer) colsSpin.getValue();
        }
        if (axisCombo != null) {
            node.boxAxis = axisCombo.getSelectedIndex() == 1 ? "X" : "Y";
        }
        if (alignCombo != null) {
            int i = alignCombo.getSelectedIndex();
            node.flowAlign = i == 1 ? "left" : i == 2 ? "right" : "center";
        }
        if (onApply != null) {
            onApply.run();
        }
        super.doOKAction();
    }
}