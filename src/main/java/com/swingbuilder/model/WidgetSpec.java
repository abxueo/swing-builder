package com.swingbuilder.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 控件注册表：描述每一种可拖拽的 Swing 控件。
 */
public class WidgetSpec {
    public final String type;
    public final String label;
    public final String category;
    public final int defW;
    public final int defH;
    public final String defText;
    public final boolean container;
    public final List<String> imports = new ArrayList<>();

    public WidgetSpec(String type, String label, String category,
                      int defW, int defH, String defText, boolean container,
                      String... imports) {
        this.type = type;
        this.label = label;
        this.category = category;
        this.defW = defW;
        this.defH = defH;
        this.defText = defText;
        this.container = container;
        for (String i : imports) {
            this.imports.add(i);
        }
    }

    // ---------------------------------------------------------------- 注册表

    private static final Map<String, WidgetSpec> REGISTRY = new LinkedHashMap<>();
    private static final Map<String, List<WidgetSpec>> BY_CATEGORY = new LinkedHashMap<>();

    private static void add(WidgetSpec s) {
        REGISTRY.put(s.type, s);
        BY_CATEGORY.computeIfAbsent(s.category, k -> new ArrayList<>()).add(s);
    }

    public static final String C_BASIC = "基础控件";
    public static final String C_TEXT = "文本控件";
    public static final String C_CONTAINER = "容器";
    public static final String C_SELECT = "选择控件";
    public static final String C_DATA = "数据展示";
    public static final String C_MENU = "菜单";
    public static final String C_WINDOW = "窗口 / 其它";

    static {
        // ---------------- 基础控件
        add(new WidgetSpec("JLabel", "标签 JLabel", C_BASIC, 80, 24, "标签", false, "javax.swing.JLabel"));
        add(new WidgetSpec("JButton", "按钮 JButton", C_BASIC, 100, 30, "按钮", false, "javax.swing.JButton"));
        add(new WidgetSpec("JCheckBox", "复选框 JCheckBox", C_BASIC, 110, 26, "复选框", false, "javax.swing.JCheckBox"));
        add(new WidgetSpec("JRadioButton", "单选框 JRadioButton", C_BASIC, 110, 26, "单选框", false, "javax.swing.JRadioButton"));
        add(new WidgetSpec("JToggleButton", "切换按钮 JToggleButton", C_BASIC, 110, 30, "切换", false, "javax.swing.JToggleButton"));
        add(new WidgetSpec("JSeparator", "分隔线 JSeparator", C_BASIC, 200, 10, "", false, "javax.swing.JSeparator"));
        add(new WidgetSpec("JProgressBar", "进度条 JProgressBar", C_BASIC, 180, 22, "", false, "javax.swing.JProgressBar"));
        add(new WidgetSpec("JSlider", "滑块 JSlider", C_BASIC, 180, 40, "", false, "javax.swing.JSlider"));

        // ---------------- 文本控件
        add(new WidgetSpec("JTextField", "文本框 JTextField", C_TEXT, 160, 28, "", false, "javax.swing.JTextField"));
        add(new WidgetSpec("JPasswordField", "密码框 JPasswordField", C_TEXT, 160, 28, "", false, "javax.swing.JPasswordField"));
        add(new WidgetSpec("JTextArea", "文本域 JTextArea", C_TEXT, 200, 90, "", false, "javax.swing.JTextArea"));
        add(new WidgetSpec("JTextPane", "富文本 JTextPane", C_TEXT, 200, 90, "", false, "javax.swing.JTextPane"));
        add(new WidgetSpec("JEditorPane", "编辑器 JEditorPane", C_TEXT, 220, 100, "", false, "javax.swing.JEditorPane"));
        add(new WidgetSpec("JFormattedTextField", "格式化框 JFormattedTextField", C_TEXT, 160, 28, "", false, "javax.swing.JFormattedTextField"));

        // ---------------- 选择控件
        add(new WidgetSpec("JComboBox", "下拉框 JComboBox", C_SELECT, 150, 28, "", false, "javax.swing.JComboBox"));
        add(new WidgetSpec("JSpinner", "微调器 JSpinner", C_SELECT, 120, 28, "", false, "javax.swing.JSpinner"));
        add(new WidgetSpec("JList", "列表 JList", C_SELECT, 160, 110, "", false, "javax.swing.JList"));
        add(new WidgetSpec("JScrollBar", "滚动条 JScrollBar", C_SELECT, 18, 150, "", false, "javax.swing.JScrollBar"));

        // ---------------- 数据展示
        add(new WidgetSpec("JTable", "表格 JTable", C_DATA, 320, 160, "", false, "javax.swing.JTable"));
        add(new WidgetSpec("JTree", "树 JTree", C_DATA, 200, 160, "", false, "javax.swing.JTree"));
        add(new WidgetSpec("JScrollPane", "滚动面板 JScrollPane", C_DATA, 220, 140, "", true, "javax.swing.JScrollPane"));
        add(new WidgetSpec("JTabbedPane", "选项卡 JTabbedPane", C_DATA, 300, 200, "", true, "javax.swing.JTabbedPane"));
        add(new WidgetSpec("JToolBar", "工具栏 JToolBar", C_DATA, 300, 36, "", true, "javax.swing.JToolBar"));
        add(new WidgetSpec("JSplitPane", "分割面板 JSplitPane", C_DATA, 300, 180, "", true, "javax.swing.JSplitPane"));

        // ---------------- 容器
        add(new WidgetSpec("JPanel", "面板 JPanel", C_CONTAINER, 220, 140, "", true, "javax.swing.JPanel"));
        add(new WidgetSpec("JDesktopPane", "桌面面板 JDesktopPane", C_CONTAINER, 320, 220, "", true, "javax.swing.JDesktopPane"));
        add(new WidgetSpec("JInternalFrame", "内部窗体 JInternalFrame", C_CONTAINER, 260, 180, "内部窗体", true, "javax.swing.JInternalFrame"));
        add(new WidgetSpec("JViewport", "视口 JViewport", C_CONTAINER, 200, 140, "", true, "javax.swing.JViewport"));

        // ---------------- 菜单
        add(new WidgetSpec("JMenuBar", "菜单栏 JMenuBar", C_MENU, 300, 24, "", true, "javax.swing.JMenuBar"));
        add(new WidgetSpec("JMenu", "菜单 JMenu", C_MENU, 100, 24, "菜单", true, "javax.swing.JMenu"));
        add(new WidgetSpec("JMenuItem", "菜单项 JMenuItem", C_MENU, 120, 24, "菜单项", false, "javax.swing.JMenuItem"));
        add(new WidgetSpec("JCheckBoxMenuItem", "复选菜单项", C_MENU, 140, 24, "复选项", false, "javax.swing.JCheckBoxMenuItem"));
        add(new WidgetSpec("JRadioButtonMenuItem", "单选菜单项", C_MENU, 140, 24, "单选项", false, "javax.swing.JRadioButtonMenuItem"));
        add(new WidgetSpec("JPopupMenu", "弹出菜单 JPopupMenu", C_MENU, 140, 80, "", true, "javax.swing.JPopupMenu"));

        // ---------------- 窗口 / 其它
        add(new WidgetSpec("JFileChooser", "文件选择器 JFileChooser", C_WINDOW, 320, 220, "", false, "javax.swing.JFileChooser"));
        add(new WidgetSpec("JColorChooser", "颜色选择器 JColorChooser", C_WINDOW, 300, 220, "", false, "javax.swing.JColorChooser"));
        add(new WidgetSpec("JOptionPane", "对话框 JOptionPane", C_WINDOW, 240, 120, "提示", false, "javax.swing.JOptionPane"));
        add(new WidgetSpec("Box", "盒式容器 Box", C_WINDOW, 160, 120, "", true, "javax.swing.Box"));
    }

    // ---------------------------------------------------------------- 查询

    public static WidgetSpec of(String type) {
        WidgetSpec s = REGISTRY.get(type);
        if (s == null) {
            return REGISTRY.get("JPanel");
        }
        return s;
    }

    public static boolean isKnown(String type) {
        return REGISTRY.containsKey(type);
    }

    public static List<String> categories() {
        return new ArrayList<>(BY_CATEGORY.keySet());
    }

    public static List<WidgetSpec> inCategory(String category) {
        return BY_CATEGORY.getOrDefault(category, new ArrayList<>());
    }

    public static List<WidgetSpec> all() {
        return new ArrayList<>(REGISTRY.values());
    }
}