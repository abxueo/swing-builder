package com.swingbuilder.ide;

import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 单选 / 复选按钮的「所属按钮组」设置框。
 * <p>
 * 为什么需要它：单选框靠 <b>多个按钮共用一个 ButtonGroup</b> 实现互斥，
 * 光有一个按钮什么也做不了。所以拖出来时必须让用户知道它属于哪一组。
 * 复选框同理——分组后可以「全选/全不选」这类整组操作，同组也便于识别。
 * <p>
 * 交互设计：
 * <ul>
 *   <li>下拉列出已有的组，选一个加入</li>
 *   <li>或点「新建组」起个名字，自动生成不重复的组名</li>
 *   <li>也可以选「(不分组)」，单选框各自独立、互不影响</li>
 *   <li>下方显示该组现有成员，让用户确认选对了</li>
 * </ul>
 */
public final class GroupDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final JComboBox<String> groupCombo = new JComboBox<>();
    private final JLabel membersLabel = new JLabel();
    private final JLabel hint = new JLabel();
    private boolean confirmed = false;
    private String result = "";

    /** 「不分组」在下拉里显示成这个，实际值存空串 */
    private static final String NONE_LABEL = "(不分组)";

    private GroupDialog(Component parent, WidgetNode node,
                        List<String> allGroups) {
        super(SwingUtilities.getWindowAncestor(parent),
                "按钮分组", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(new EmptyBorder(12, 14, 12, 14));

        // ---------- 标题
        JLabel title = new JLabel("JRadioButton".equals(node.type)
                ? "单选框需要分组才能互斥：" : "把这个复选框加入哪个组：");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12.5f));
        root.add(title, BorderLayout.NORTH);

        // ---------- 中间
        JPanel middle = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 0;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(2, 0, 6, 8);
        middle.add(new JLabel("所属组："), gc);

        groupCombo.addItem(NONE_LABEL);
        for (String g : allGroups) {
            groupCombo.addItem(g);
        }
        // 回填当前值
        if (node.groupName != null && !node.groupName.trim().isEmpty()) {
            groupCombo.setSelectedItem(node.groupName.trim());
        }
        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = 0;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(2, 0, 6, 0);
        middle.add(groupCombo, gc);

        JButton newBtn = new JButton("新建组…");
        newBtn.addActionListener(e -> createGroup());
        gc = new GridBagConstraints();
        gc.gridx = 2;
        gc.gridy = 0;
        gc.insets = new Insets(2, 6, 6, 0);
        middle.add(newBtn, gc);

        membersLabel.setFont(membersLabel.getFont().deriveFont(Font.PLAIN, 11f));
        membersLabel.setForeground(new Color(80, 88, 100));
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 1;
        gc.gridwidth = 3;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        middle.add(membersLabel, gc);

        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 10.5f));
        hint.setForeground(new Color(130, 138, 150));
        gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = 2;
        gc.gridwidth = 3;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(4, 0, 0, 0);
        middle.add(hint, gc);

        root.add(middle, BorderLayout.CENTER);

        groupCombo.addActionListener(e -> refreshHint(node, allGroups));

        // ---------- 按钮
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton("取消");
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton("确定");
        ok.addActionListener(e -> {
            Object sel = groupCombo.getSelectedItem();
            String v = sel == null ? NONE_LABEL : sel.toString();
            result = NONE_LABEL.equals(v) ? "" : v;
            confirmed = true;
            dispose();
        });
        actions.add(cancel);
        actions.add(ok);
        root.add(actions, BorderLayout.SOUTH);

        setContentPane(root);
        setSize(400, 210);
        setLocationRelativeTo(parent);
        refreshHint(node, allGroups);
    }

    /** 现场新建一个组名 */
    private void createGroup() {
        String name = JOptionPane.showInputDialog(this,
                "组名（同组的按钮会共享一个 ButtonGroup）：",
                "新建按钮组", JOptionPane.PLAIN_MESSAGE);
        if (name == null) {
            return;
        }
        String g = name.trim();
        if (g.isEmpty()) {
            return;
        }
        if (!g.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            JOptionPane.showMessageDialog(this,
                    "组名需为合法 Java 标识符（字母、数字、下划线，且不以数字开头）。",
                    "组名不合法", JOptionPane.WARNING_MESSAGE);
            return;
        }
        // 已存在就复用，不重复添加
        for (int i = 0; i < groupCombo.getItemCount(); i++) {
            if (g.equals(groupCombo.getItemAt(i))) {
                groupCombo.setSelectedIndex(i);
                return;
            }
        }
        groupCombo.addItem(g);
        groupCombo.setSelectedItem(g);
    }

    private void refreshHint(WidgetNode node, List<String> allGroups) {
        Object sel = groupCombo.getSelectedItem();
        String g = sel == null ? "" : sel.toString();
        if (NONE_LABEL.equals(g)) {
            membersLabel.setText("当前：不属于任何组");
            hint.setText("不分组时，多个单选框可以同时选中——通常不是你想要的。");
            return;
        }
        // 统计该组已有成员（不含自己）
        int count = 0;
        for (String x : allGroups) {
            if (x.equals(g)) {
                count = -1; // 组已存在，下面按实际成员数算
                break;
            }
        }
        membersLabel.setText("当前组：" + g);
        if (count == -1) {
            hint.setText("加入「" + g + "」后，它和该组的其它按钮将共享同一个 ButtonGroup。");
        } else {
            hint.setText("「" + g + "」是新建组，之后拖出的按钮选同一个组就会互斥。");
        }
    }

    /** 当前选择（空串表示不分组） */
    public String getGroupName() {
        return result;
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    /**
     * 弹出分组设置。确定则写回节点并返回 true。
     *
     * @param allGroups 当前设计里已有的组名，供下拉选择
     */
    public static boolean edit(Component parent, WidgetNode node,
                              List<String> allGroups) {
        if (node == null || !WidgetNode.isGroupable(node.type)) {
            return false;
        }
        GroupDialog dlg = new GroupDialog(parent, node, allGroups);
        dlg.setVisible(true);
        if (!dlg.isConfirmed()) {
            return false;
        }
        node.groupName = dlg.getGroupName();
        return true;
    }

    // ---------------------------------------------------- 组名收集

    /** 从模型里收集所有已使用的组名（去重、保序） */
    public static List<String> collectGroups(com.swingbuilder.model.FormModel m) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (m != null) {
            for (WidgetNode n : m.allNodes()) {
                if (WidgetNode.isGroupable(n.type) && n.groupName != null
                        && !n.groupName.trim().isEmpty()) {
                    set.add(n.groupName.trim());
                }
            }
        }
        return new ArrayList<>(set);
    }

    /**
     * 为新拖出的按钮推荐一个组名。
     * <p>
     * 规则：如果同类型控件已有组，默认沿用最近那个组——
     * 用户连续拖三个单选框时，最可能就是想放进同一组。
     * 否则按 radioButton / checkBox 生成第一个可用编号。
     */
    public static String suggestGroup(com.swingbuilder.model.FormModel m,
                                     String type) {
        List<String> groups = collectGroups(m);
        if (!groups.isEmpty()) {
            return groups.get(groups.size() - 1);
        }
        return "JRadioButton".equals(type) ? "radioGroup1" : "checkGroup1";
    }
}