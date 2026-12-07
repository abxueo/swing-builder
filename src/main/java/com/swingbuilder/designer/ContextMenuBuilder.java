package com.swingbuilder.designer;

import com.swingbuilder.model.EventSpec;
import com.swingbuilder.model.WidgetNode;

import java.awt.event.ActionListener;
import java.util.List;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;

/**
 * 控件右键菜单构建器。
 * <p>
 * 菜单项分四组：编辑（复制/剪切/粘贴/删除/重命名）、层级（置顶置底）、
 * 容器（布局切换/整理子控件/包裹面板）、事件（创建监听器）。
 * 不可用的项会灰掉并给出原因，而不是直接隐藏，方便用户理解为什么不能点。
 */
public class ContextMenuBuilder {

    /** 菜单动作回调 */
    public interface Actions {
        void duplicate(WidgetNode node);

        void cut(WidgetNode node);

        void pasteInto(WidgetNode container);

        void delete(WidgetNode node);

        void rename(WidgetNode node);

        /** 编辑下拉框/列表/表格等控件的选项内容 */
        void editItems(WidgetNode node);

        /** 设置单选/复选按钮所属的按钮组 */
        void editGroup(WidgetNode node);

        /** 编辑 JTable 的表格数据（行列、内容、合并、尺寸） */
        void editTable(WidgetNode node);

        void moveToFront(WidgetNode node);

        void moveToBack(WidgetNode node);

        void alignText(WidgetNode node, String align);

        void changeLayout(WidgetNode container, String layout);

        void arrangeChildren(WidgetNode container);

        void wrapInPanel(WidgetNode node);

        void createEvent(WidgetNode node, EventSpec spec);

        /** AI 生成指定事件方法的实现 */
        void aiGenerate(WidgetNode node, String methodName);

        /** 对当前文件做 AI 语法修复 */
        void aiFixSyntax();

        /** AI 助手：任何控件都能用，不要求已创建事件 */
        void aiAssistant(WidgetNode node);

        /** AI 全文件检测：完整性、结构、语法、隐患 */
        void aiReview();

        void editLayoutParams(WidgetNode container);
    }

    private final DesignerCanvas canvas;
    private final Actions actions;

    public ContextMenuBuilder(DesignerCanvas canvas, Actions actions) {
        this.canvas = canvas;
        this.actions = actions;
    }

    /**
     * 为指定节点构建右键菜单。node 为 null 时构建画布级菜单。
     */
    public JPopupMenu build(WidgetNode node) {
        JPopupMenu menu = new JPopupMenu();
        if (node == null) {
            buildCanvasMenu(menu);
            return menu;
        }

        boolean isRoot = node == model_root();
        boolean free = canvas.canFreeLayout(node);

        // ---------------- 编辑
        JMenuItem dup = item("复制", "Ctrl+D", () -> actions.duplicate(node));
        dup.setEnabled(!isRoot);
        menu.add(dup);

        JMenuItem cut = item("剪切", "Ctrl+X", () -> actions.cut(node));
        cut.setEnabled(!isRoot);
        menu.add(cut);

        WidgetNode sel = canvas.getSelected();
        WidgetNode pasteTarget = (sel != null && isContainer(sel)) ? sel : model_root();
        JMenuItem paste = item("粘贴到「" + pasteTarget.name + "」", "Ctrl+V",
                () -> actions.pasteInto(pasteTarget));
        paste.setEnabled(!isRoot && hasClipboard());
        menu.add(paste);

        JMenuItem del = item("删除", "Delete", () -> actions.delete(node));
        del.setEnabled(!isRoot);
        menu.add(del);

        JMenuItem rename = item("重命名…", null, () -> actions.rename(node));
        rename.setEnabled(!isRoot);
        menu.add(rename);

        // 单选/复选：设置所属按钮组（决定互斥范围）
        if (WidgetNode.isGroupable(node.type)) {
            String cur = node.groupName == null || node.groupName.trim().isEmpty()
                    ? "未分组" : node.groupName.trim();
            menu.add(item("设置分组…（当前：" + cur + "）", null,
                    () -> actions.editGroup(node)));
        }

        // 表格：走完整的表格编辑器（行列/内容/合并/尺寸）
        if ("JTable".equals(node.type)) {
            menu.add(item("编辑表格数据…", null,
                    () -> actions.editTable(node)));
        } else if (WidgetNode.supportsItems(node.type)) {
            // 下拉框/列表：设置条目内容
            menu.add(item("设置内容…", null,
                    () -> actions.editItems(node)));
        }

        menu.addSeparator();

        // ---------------- 层级
        JMenu zOrder = new JMenu("层级");
        JMenuItem front = item("置于顶层", null, () -> actions.moveToFront(node));
        JMenuItem back = item("置于底层", null, () -> actions.moveToBack(node));
        front.setEnabled(!isRoot);
        back.setEnabled(!isRoot);
        zOrder.add(front);
        zOrder.add(back);
        zOrder.setEnabled(!isRoot);
        menu.add(zOrder);

        // ---------------- 文字对齐（有文字的控件才有意义）
        if (supportsText(node.type)) {
            JMenu align = new JMenu("文字对齐");
            align.add(item("左对齐", null, () -> actions.alignText(node, "left")));
            align.add(item("居中", null, () -> actions.alignText(node, "center")));
            align.add(item("右对齐", null, () -> actions.alignText(node, "right")));
            menu.add(align);
        }

        // ---------------- 容器专属
        if (isContainer(node)) {
            menu.addSeparator();
            buildContainerMenu(menu, node);
        }

        // ---------------- 事件
        List<EventSpec> events = EventSpec.forType(node.type);
        if (!events.isEmpty()) {
            menu.addSeparator();
            JMenu evMenu = new JMenu("创建事件");
            for (EventSpec spec : events) {
                String method = EventSpec.methodName(node.name, spec.suffix);
                boolean exists = node.events.contains(method);
                JMenuItem mi = item(spec.label + "   " + method, null,
                        () -> actions.createEvent(node, spec));
                if (exists) {
                    mi.setText(mi.getText() + "   [已创建]");
                }
                evMenu.add(mi);
            }
            menu.add(evMenu);

            // AI 助手：对所有控件开放，不要求已创建事件
            menu.addSeparator();
            menu.add(item("AI 助手…（可 @ 引用其他控件）", null,
                    () -> actions.aiAssistant(node)));

            // 已有事件方法时，额外给一个直达入口
            if (!node.events.isEmpty()) {
                JMenu aiMenu = new JMenu("AI 填充事件方法");
                for (String method : node.events) {
                    aiMenu.add(item(method + "()", null,
                            () -> actions.aiGenerate(node, method)));
                }
                menu.add(aiMenu);
            }

            // AI 助手：对所有控件开放，不要求已创建事件
            menu.addSeparator();
            menu.add(item("AI 助手…（可 @ 引用其他控件）", null,
                    () -> actions.aiAssistant(node)));

            // 已有事件方法时，额外给一个直达入口
            if (!node.events.isEmpty()) {
                JMenu aiMenu = new JMenu("AI 填充事件方法");
                for (String method : node.events) {
                    aiMenu.add(item(method + "()", null,
                            () -> actions.aiGenerate(node, method)));
                }
                menu.add(aiMenu);
            }
        }

        // ---------------- 状态提示
        if (!free && !isRoot) {
            menu.addSeparator();
            JMenuItem hint = new JMenuItem("位置由「"
                    + parentLayoutName(node) + "」布局决定，不能拖动");
            hint.setEnabled(false);
            menu.add(hint);
        }
        return menu;
    }

    private void buildCanvasMenu(JPopupMenu menu) {
        WidgetNode root = model_root();
        if (root == null) {
            return;
        }
        JMenuItem paste = item("粘贴到「" + root.name + "」", "Ctrl+V",
                () -> actions.pasteInto(root));
        paste.setEnabled(hasClipboard());
        menu.add(paste);
        menu.addSeparator();

        JMenu layout = new JMenu("根容器布局");
        addLayoutItems(layout, root);
        menu.add(layout);

        menu.add(item("整理根容器子控件", null, () -> actions.arrangeChildren(root)));

        menu.addSeparator();
        menu.add(item("AI 助手…（从这里也能打开）", null, () -> actions.aiAssistant(root)));
        menu.add(item("AI 修复语法错误", null, () -> actions.aiFixSyntax()));
        menu.add(item("AI 检测全文件…", null, () -> actions.aiReview()));
    }

    private void buildContainerMenu(JPopupMenu menu, WidgetNode node) {
        JMenu layout = new JMenu("切换布局管理器");
        addLayoutItems(layout, node);
        menu.add(layout);

        boolean hasParams = "GridLayout".equals(node.layout)
                || "BoxLayout".equals(node.layout)
                || "FlowLayout".equals(node.layout)
                || "GridBagLayout".equals(node.layout);
        JMenuItem params = item("设置布局参数…", null, () -> actions.editLayoutParams(node));
        params.setEnabled(hasParams);
        menu.add(params);

        menu.add(item("整理子控件", null, () -> actions.arrangeChildren(node)));
        menu.add(item("包裹进新面板", null, () -> actions.wrapInPanel(node)));
    }

    private void addLayoutItems(JMenu parent, WidgetNode node) {
        ButtonGroup group = new ButtonGroup();
        String[] layouts = {"null", "BorderLayout", "FlowLayout", "GridLayout",
                "CardLayout", "BoxLayout", "GridBagLayout"};
        String[] labels = {"null（绝对布局，可自由拖动）", "BorderLayout（5 区域）",
                "FlowLayout（流式排列）", "GridLayout（网格均分）",
                "CardLayout（卡片切换）", "BoxLayout（单轴排列）",
                "GridBagLayout（约束网格）"};
        for (int i = 0; i < layouts.length; i++) {
            String lv = layouts[i];
            JRadioButtonMenuItem mi = new JRadioButtonMenuItem(labels[i],
                    lv.equals(node.layout == null ? "null" : node.layout));
            mi.addActionListener(e -> actions.changeLayout(node, lv));
            group.add(mi);
            parent.add(mi);
        }
    }

    // ---------------------------------------------------------------- 工具

    private WidgetNode model_root() {
        return canvas.getModel() == null ? null : canvas.getModel().root;
    }

    private boolean isContainer(WidgetNode n) {
        return com.swingbuilder.model.WidgetSpec.of(n.type).container;
    }

    private boolean supportsText(String type) {
        switch (type) {
            case "JLabel":
            case "JButton":
            case "JCheckBox":
            case "JRadioButton":
            case "JToggleButton":
            case "JTextField":
            case "JPasswordField":
            case "JTextArea":
            case "JFormattedTextField":
                return true;
            default:
                return false;
        }
    }

    private String parentLayoutName(WidgetNode node) {
        if (canvas.getModel() == null) {
            return "?";
        }
        WidgetNode p = canvas.getModel().parentOf(node);
        if (p == null) {
            return "?";
        }
        return p.layout == null ? "null" : p.layout;
    }

    /** 剪贴板是否有内容（由 DesignerCanvas 维护） */
    private boolean hasClipboard() {
        return canvas.hasClipboard();
    }

    private JMenuItem item(String text, String accel, Runnable action) {
        JMenuItem mi = new JMenuItem(text);
        if (accel != null) {
            mi.setAccelerator(javax.swing.KeyStroke.getKeyStroke(accel));
        }
        mi.addActionListener(e -> action.run());
        return mi;
    }
}