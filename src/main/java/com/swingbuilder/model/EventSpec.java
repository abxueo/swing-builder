package com.swingbuilder.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 事件类型注册表：描述某个控件能创建哪些监听器。
 * <p>
 * 每种事件记录：显示名、方法名后缀、导入语句、监听器接口、
 * add 方法名，以及生成方法的参数类型。代码生成器据此产出：
 * <pre>
 *   xxx.addActionListener(e -&gt; onXxxClick(e));
 * </pre>
 * 以及独立的 EVENTS 区段里的方法骨架。
 * <p>
 * {@link #adapterType} 用于多方法监听器：像 MouseListener 有 5 个方法、
 * DocumentListener 有 3 个，直接 new 接口会因未实现全部方法而编译失败，
 * 必须改用对应的 Adapter 抽象类。
 */
public class EventSpec {

    /** 显示名，如"点击 (ActionListener)" */
    public final String label;
    /** 方法名后缀，如 "Click"，最终方法名 on + 控件名 + Click */
    public final String suffix;
    /** 需要的 import */
    public final String[] imports;
    /** 监听器接口全名，如 java.awt.event.ActionListener */
    public final String listenerType;
    /** 注册方法名，如 addActionListener */
    public final String addMethod;
    /** 回调方法名，如 actionPerformed / mouseClicked / insertUpdate */
    public final String callbackMethod;
    /** 回调参数类型，如 java.awt.event.ActionEvent */
    public final String paramType;
    /** 多方法监听器对应的适配器类；null 表示可以直接用接口 */
    public final String adapterType;

    public EventSpec(String label, String suffix, String listenerType,
                     String addMethod, String callbackMethod, String paramType,
                     String[] imports, String adapterType) {
        this.label = label;
        this.suffix = suffix;
        this.listenerType = listenerType;
        this.addMethod = addMethod;
        this.callbackMethod = callbackMethod;
        this.paramType = paramType;
        this.imports = imports;
        this.adapterType = adapterType;
    }

    public EventSpec(String label, String suffix, String listenerType,
                     String addMethod, String callbackMethod, String paramType,
                     String... imports) {
        this(label, suffix, listenerType, addMethod, callbackMethod, paramType,
                imports, null);
    }

    /**
     * 生成匿名类时实际继承/实现的类型：
     * 有适配器就用适配器（才能只覆盖需要的方法），否则用接口本身。
     */
    public String anonymousBaseType() {
        return adapterType != null ? adapterType : listenerType;
    }

    // ---------------------------------------------------------------- 注册表

    private static final List<EventSpec> ALL = new ArrayList<>();

    private static void reg(EventSpec s) {
        ALL.add(s);
    }

    static {
        // 单方法接口，可直接 lambda
        reg(new EventSpec("点击", "Click",
                "java.awt.event.ActionListener", "addActionListener",
                "actionPerformed", "java.awt.event.ActionEvent",
                "java.awt.event.ActionEvent", "java.awt.event.ActionListener"));

        // MouseListener 有 5 个方法，必须用 MouseAdapter
        reg(new EventSpec("鼠标单击", "MouseClick",
                "java.awt.event.MouseListener", "addMouseListener",
                "mouseClicked", "java.awt.event.MouseEvent",
                new String[]{"java.awt.event.MouseEvent", "java.awt.event.MouseAdapter"},
                "java.awt.event.MouseAdapter"));

        reg(new EventSpec("鼠标双击", "MouseDoubleClick",
                "java.awt.event.MouseListener", "addMouseListener",
                "mouseClicked", "java.awt.event.MouseEvent",
                new String[]{"java.awt.event.MouseEvent", "java.awt.event.MouseAdapter"},
                "java.awt.event.MouseAdapter"));

        // KeyListener 有 3 个方法，用 KeyAdapter
        reg(new EventSpec("键盘按键", "KeyPress",
                "java.awt.event.KeyListener", "addKeyListener",
                "keyPressed", "java.awt.event.KeyEvent",
                new String[]{"java.awt.event.KeyEvent", "java.awt.event.KeyAdapter"},
                "java.awt.event.KeyAdapter"));

        // DocumentListener 有 3 个方法，没有官方 Adapter，用匿名类补全
        reg(new EventSpec("内容改变", "TextChange",
                "javax.swing.event.DocumentListener", "getDocument().addDocumentListener",
                "insertUpdate", "javax.swing.event.DocumentEvent",
                "javax.swing.event.DocumentEvent", "javax.swing.event.DocumentListener"));

        // FocusListener 有 2 个方法，用 FocusAdapter
        reg(new EventSpec("获得/失去焦点", "Focus",
                "java.awt.event.FocusListener", "addFocusListener",
                "focusLost", "java.awt.event.FocusEvent",
                new String[]{"java.awt.event.FocusEvent", "java.awt.event.FocusAdapter"},
                "java.awt.event.FocusAdapter"));

        // 单方法接口
        reg(new EventSpec("选中项改变", "SelectionChange",
                "javax.swing.event.ListSelectionListener", "addListSelectionListener",
                "valueChanged", "javax.swing.event.ListSelectionEvent",
                "javax.swing.event.ListSelectionEvent",
                "javax.swing.event.ListSelectionListener"));

        reg(new EventSpec("树节点选中", "TreeSelect",
                "javax.swing.event.TreeSelectionListener", "addTreeSelectionListener",
                "valueChanged", "javax.swing.event.TreeSelectionEvent",
                "javax.swing.event.TreeSelectionEvent",
                "javax.swing.event.TreeSelectionListener"));

        reg(new EventSpec("值改变", "ValueChange",
                "javax.swing.event.ChangeListener", "addChangeListener",
                "stateChanged", "javax.swing.event.ChangeEvent",
                "javax.swing.event.ChangeEvent", "javax.swing.event.ChangeListener"));

        // WindowListener 有 7 个方法，用 WindowAdapter
        reg(new EventSpec("窗口关闭", "WindowClosing",
                "java.awt.event.WindowListener", "addWindowListener",
                "windowClosing", "java.awt.event.WindowEvent",
                new String[]{"java.awt.event.WindowEvent", "java.awt.event.WindowAdapter"},
                "java.awt.event.WindowAdapter"));

        // ComponentListener 有 4 个方法，用 ComponentAdapter
        reg(new EventSpec("组件显示/隐藏", "ComponentShown",
                "java.awt.event.ComponentListener", "addComponentListener",
                "componentShown", "java.awt.event.ComponentEvent",
                new String[]{"java.awt.event.ComponentEvent", "java.awt.event.ComponentAdapter"},
                "java.awt.event.ComponentAdapter"));

        reg(new EventSpec("滚动", "Scroll",
                "javax.swing.event.ChangeListener", "addChangeListener",
                "stateChanged", "javax.swing.event.ChangeEvent",
                "javax.swing.event.ChangeEvent", "javax.swing.event.ChangeListener"));
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 返回某控件类型支持的事件列表。
     * 只返回该控件真正能挂上的监听器，避免生成编译不过的代码。
     */
    public static List<EventSpec> forType(String type) {
        List<EventSpec> out = new ArrayList<>();
        String t = type == null ? "" : type;

        // 按钮类：点击
        if (t.endsWith("Button") || "JButton".equals(t) || "JToggleButton".equals(t)) {
            add(out, "Click");
        }
        // 复选框 / 单选框：点击 + 值改变
        if ("JCheckBox".equals(t) || "JRadioButton".equals(t)
                || "JCheckBoxMenuItem".equals(t) || "JRadioButtonMenuItem".equals(t)) {
            add(out, "Click");
        }
        // 菜单项：点击
        if ("JMenuItem".equals(t) || "JMenu".equals(t)) {
            add(out, "Click");
        }
        // 下拉框：点击（选择变化）
        if ("JComboBox".equals(t)) {
            add(out, "Click");
        }
        // 文本框类：回车 + 内容改变 + 焦点
        if ("JTextField".equals(t) || "JPasswordField".equals(t)
                || "JFormattedTextField".equals(t)) {
            add(out, "Click");
            add(out, "TextChange");
            add(out, "Focus");
        }
        // 多行文本：内容改变 + 焦点
        if ("JTextArea".equals(t) || "JTextPane".equals(t) || "JEditorPane".equals(t)) {
            add(out, "TextChange");
            add(out, "Focus");
        }
        // 列表：选中变化
        if ("JList".equals(t)) {
            add(out, "SelectionChange");
        }
        // 表格：选中变化
        if ("JTable".equals(t)) {
            add(out, "SelectionChange");
        }
        // 树：节点选中
        if ("JTree".equals(t)) {
            add(out, "TreeSelect");
        }
        // 滑块 / 微调器 / 进度 / 滚动条：值改变
        if ("JSlider".equals(t) || "JSpinner".equals(t) || "JScrollBar".equals(t)) {
            add(out, "ValueChange");
        }
        // 选项卡：切换
        if ("JTabbedPane".equals(t)) {
            add(out, "ValueChange");
        }
        // 窗口类：关闭
        if ("JFrame".equals(t) || "JDialog".equals(t) || "JInternalFrame".equals(t)) {
            add(out, "WindowClosing");
        }
        // 所有可视组件都能加鼠标 / 键盘 / 焦点
        add(out, "MouseClick");
        add(out, "MouseDoubleClick");
        add(out, "Focus");
        if (!"JLabel".equals(t) && !"JSeparator".equals(t)) {
            add(out, "KeyPress");
        }

        return out;
    }

    private static void add(List<EventSpec> out, String suffix) {
        for (EventSpec s : ALL) {
            if (s.suffix.equals(suffix)) {
                if (!out.contains(s)) {
                    out.add(s);
                }
                return;
            }
        }
    }

    /** 所有已注册的事件后缀，供名称反查使用 */
    public static java.util.List<String> allSuffixes() {
        java.util.List<String> out = new ArrayList<>();
        for (EventSpec s : ALL) {
            if (!out.contains(s.suffix)) {
                out.add(s.suffix);
            }
        }
        return out;
    }

    public static EventSpec bySuffix(String suffix) {
        for (EventSpec s : ALL) {
            if (s.suffix.equals(suffix)) {
                return s;
            }
        }
        return null;
    }

    /** 生成事件方法名：on + 首字母大写的控件名 + 后缀 */
    public static String methodName(String widgetName, String suffix) {
        return "on" + capitalize(widgetName) + suffix;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}