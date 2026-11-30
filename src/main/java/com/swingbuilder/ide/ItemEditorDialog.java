package com.swingbuilder.ide;

import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 选项内容编辑框。
 * <p>
 * 用于 JComboBox / JList / JTable / JRadioButton 这类"需要预先给出条目"
 * 的控件。拖出来时自动弹出，之后可从右键菜单再次打开修改。
 * <p>
 * 交互设计：
 * <ul>
 *   <li>上方一个列表显示已有条目，双击可就地改</li>
 *   <li>下方输入框 + 「添加」按钮，回车也能加</li>
 *   <li>「删除」移除选中项，「上移 / 下移」调整顺序</li>
 *   <li>确定后把结果写回节点；取消则不动</li>
 * </ul>
 */
public final class ItemEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final DefaultListModel<String> listModel = new DefaultListModel<>();
    private final JList<String> list = new JList<>(listModel);
    private final JTextField input = new JTextField();
    private final JLabel hint = new JLabel();
    private boolean confirmed = false;

    private ItemEditorDialog(Component parent, WidgetNode node) {
        super(SwingUtilities.getWindowAncestor(parent),
                "设置内容", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(new EmptyBorder(10, 12, 10, 12));

        // ---------- 顶部说明
        JLabel title = new JLabel(titleFor(node.type));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 12.5f));
        root.add(title, BorderLayout.NORTH);

        // ---------- 中间：列表
        list.setVisibleRowCount(8);
        list.setFont(list.getFont().deriveFont(Font.PLAIN, 12f));
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    editSelected();
                }
            }
        });
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(320, 170));
        root.add(sp, BorderLayout.CENTER);

        // ---------- 底部：输入 + 操作按钮
        JPanel bottom = new JPanel(new BorderLayout(0, 8));

        JPanel addRow = new JPanel(new BorderLayout(6, 0));
        input.setToolTipText("输入一项内容，回车或点「添加」");
        input.addActionListener(e -> addItem());
        addRow.add(input, BorderLayout.CENTER);
        JButton addBtn = new JButton("添加");
        addBtn.addActionListener(e -> addItem());
        addRow.add(addBtn, BorderLayout.EAST);
        bottom.add(addRow, BorderLayout.NORTH);

        JPanel ops = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton editBtn = new JButton("修改");
        editBtn.addActionListener(e -> editSelected());
        JButton delBtn = new JButton("删除");
        delBtn.addActionListener(e -> removeSelected());
        JButton upBtn = new JButton("上移");
        upBtn.addActionListener(e -> move(-1));
        JButton downBtn = new JButton("下移");
        downBtn.addActionListener(e -> move(1));
        ops.add(editBtn);
        ops.add(delBtn);
        ops.add(upBtn);
        ops.add(downBtn);
        bottom.add(ops, BorderLayout.CENTER);

        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 10.5f));
        hint.setForeground(new Color(120, 128, 140));
        bottom.add(hint, BorderLayout.SOUTH);

        root.add(bottom, BorderLayout.SOUTH);

        // ---------- 确定 / 取消
        JButton cancel = new JButton("取消");
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton("确定");
        ok.addActionListener(e -> {
            confirmed = true;
            dispose();
        });

        JPanel outer = new JPanel(new BorderLayout());
        outer.add(root, BorderLayout.CENTER);
        JPanel okBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        okBar.add(cancel);
        okBar.add(ok);
        outer.add(okBar, BorderLayout.SOUTH);
        setContentPane(outer);

        // 载入现有条目
        if (node.items != null) {
            for (String it : node.items) {
                listModel.addElement(it);
            }
        }
        updateHint(node.type);

        setSize(380, 380);
        setLocationRelativeTo(parent);
        SwingUtilities.invokeLater(input::requestFocusInWindow);
    }

    private static String titleFor(String type) {
        switch (type == null ? "" : type) {
            case "JComboBox":
                return "下拉框的选项内容";
            case "JList":
                return "列表的条目内容";
            case "JTable":
                return "表格的列名";
            case "JRadioButton":
            case "JCheckBox":
                return "选项名称";
            case "JTabbedPane":
                return "标签页标题";
            default:
                return "内容";
        }
    }

    private void updateHint(String type) {
        int n = listModel.size();
        String extra = "每行一项，顺序即显示顺序。";
        if ("JTable".equals(type)) {
            extra = "每项是一列的名字；生成时会给 3 行空单元格占位。";
        }
        hint.setText("共 " + n + " 项。" + extra);
    }

    private void addItem() {
        String v = input.getText() == null ? "" : input.getText().trim();
        if (v.isEmpty()) {
            return;
        }
        listModel.addElement(v);
        input.setText("");
        list.setSelectedIndex(listModel.size() - 1);
        list.ensureIndexIsVisible(listModel.size() - 1);
        updateHint("");
    }

    private void editSelected() {
        int i = list.getSelectedIndex();
        if (i < 0) {
            return;
        }
        String old = listModel.get(i);
        Object v = JOptionPane.showInputDialog(this, "修改这一项：",
                "修改", JOptionPane.PLAIN_MESSAGE, null, null, old);
        if (v != null) {
            String s = v.toString().trim();
            if (!s.isEmpty()) {
                listModel.set(i, s);
            }
        }
    }

    private void removeSelected() {
        int i = list.getSelectedIndex();
        if (i >= 0) {
            listModel.remove(i);
            if (!listModel.isEmpty()) {
                list.setSelectedIndex(Math.min(i, listModel.size() - 1));
            }
            updateHint("");
        }
    }

    private void move(int delta) {
        int i = list.getSelectedIndex();
        int j = i + delta;
        if (i < 0 || j < 0 || j >= listModel.size()) {
            return;
        }
        String v = listModel.remove(i);
        listModel.add(j, v);
        list.setSelectedIndex(j);
    }

    /** 当前编辑结果 */
    public List<String> getItems() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < listModel.size(); i++) {
            out.add(listModel.get(i));
        }
        return out;
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    /**
     * 弹出编辑框。用户点「确定」则把内容写回节点并返回 true。
     * <p>
     * 取消时不改动节点——这样"拖出来后反悔"不会留下半成品。
     */
    public static boolean edit(Component parent, WidgetNode node) {
        if (node == null || !WidgetNode.supportsItems(node.type)) {
            return false;
        }
        ItemEditorDialog dlg = new ItemEditorDialog(parent, node);
        dlg.setVisible(true);
        if (!dlg.isConfirmed()) {
            return false;
        }
        node.items.clear();
        node.items.addAll(dlg.getItems());
        return true;
    }
}