package com.swingbuilder.codegen;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

/**
 * 把 FormModel 生成为可直接编译运行的 Java 源码。
 * <p>
 * 生成顺序：深度优先。每个节点先实例化 + 配置属性，再递归生成子节点，
 * 最后把子节点挂到父容器，保证引用不存在前向依赖。
 */
public class CodeGenerator {

    public static final String CODE_BEGIN =
            "// ==== Swing Builder: BEGIN (auto-generated, do not edit) ====";
    public static final String CODE_END =
            "// ==== Swing Builder: END ====";

    private final FormModel model;
    private final StringBuilder sb = new StringBuilder();
    private int indent = 0;  // 类体层级；1 表示类的直接成员  // 类体层级；1 表示类的直接成员

    private CodeGenerator(FormModel model) {
        this.model = model;
    }

    /** 生成完整文件（含包声明与 import），用于首次创建。 */
    public static String generateFullFile(FormModel model) {
        return generateFullFile(model, "");
    }

    /**
     * 生成完整文件。
     *
     * @param existingEvents 源码里已有的 EVENTS 区段内容，原样保留
     */
    public static String generateFullFile(FormModel model, String existingEvents) {
        CodeGenerator g = new CodeGenerator(model);
        g.existingEventsBody = existingEvents == null ? "" : existingEvents;
        g.emitFile();
        return g.sb.toString();
    }

    /**
     * 只生成自动代码区段（字段 + 访问器 + initComponents），不含 EVENTS。
     * <p>
     * 缩进必须与 {@link #emitFile()} 里的类体层级一致（indent=1），
     * 否则整段内容会被替换成顶格形式，与文件其余部分风格割裂，
     * 且容易在拼接处丢失换行导致语法错误。
     */
    public static String generateCodeBlockOnly(FormModel model) {
        CodeGenerator g = new CodeGenerator(model);
        g.indent = 1;                       // 与 emitFile 的类体缩进对齐
        g.line(CODE_BEGIN);
        g.emitFields();
        g.emitGetters();
        g.emitInitComponents();
        // 构造函数必须放进来：setSize(w, h) 就在里面。
        // 早期版本把它留在区段外，导致改了窗体宽高后，
        // 画布变了但代码里的 setSize 永远不变。
        g.emitConstructor();
        g.line(CODE_END);
        return g.sb.toString();
    }

    /**
     * 生成可同步的代码区段（自动代码 + EVENTS）。
     * 仅用于一次性产出，不要用于 replaceRegion。
     */
    public static String generateSyncBlock(FormModel model) {
        return generateSyncBlock(model, "");
    }

    public static String generateSyncBlock(FormModel model, String existingEvents) {
        CodeGenerator g = new CodeGenerator(model);
        g.existingEventsBody = existingEvents == null ? "" : existingEvents;
        g.indent = 1;                       // 与类体缩进对齐
        g.line(CODE_BEGIN);
        g.emitFields();
        g.emitGetters();
        g.emitInitComponents();
        g.line(CODE_END);
        g.blank();
        g.emitEventsBlock();
        return g.sb.toString();
    }

    // ------------------------------------------------------------------ 文件

    private void emitFile() {
        if (model.packageName != null && !model.packageName.isEmpty()) {
            line("package " + model.packageName + ";");
            blank();
        }
        line("import javax.swing.*;");
        line("import java.awt.*;");
        line("import java.awt.Insets;");

        // 事件用到的监听器接口，按需导入，避免生成无法编译的代码
        java.util.Set<String> evImports = EventGenerator.requiredImports(model);
        if (!evImports.isEmpty()) {
            java.util.List<String> sorted = new java.util.ArrayList<>(evImports);
            java.util.Collections.sort(sorted);
            for (String imp : sorted) {
                line("import " + imp + ";");
            }
        }
        blank();
        line("public class " + model.className + " extends " + model.superClass + " {");
        indent++;
        blank();
        line(CODE_BEGIN);
        emitFields();
        emitGetters();
        emitInitComponents();
        // 构造函数放在自动区内，里面的 setSize(宽, 高) 才能跟随窗体尺寸变化
        emitConstructor();
        line(CODE_END);
        blank();
        emitEventsBlock();
        blank();
        // MODEL 注释块：设计数据快照，供下次打开时还原设计器状态。
        // 必须由生成器自己输出，否则新建的文件会缺这块，导致二次同步错位。
        for (String l : ModelSerializer.toCommentBlock(model).split("\\R")) {
            line(l);
        }
        blank();
        emitMain();
        indent--;
        line("}");
    }

    /**
     * 生成 EVENTS 区段（用户业务代码的安全区，设计器不覆盖）。
     * <p>
     * 缩进说明：buildBody 返回的内容已自带 4 空格缩进（类成员层级），
     * 这里不能再加一层，否则会变成 8 空格，与保留的旧代码缩进不一致。
     */
    private void emitEventsBlock() {
        line(EventGenerator.EVENTS_BEGIN);
        String body = EventGenerator.buildBody(model, existingEventsBody);
        if (body != null && !body.isEmpty()) {
            for (String l : body.split("\\R", -1)) {
                if (l.isEmpty()) {
                    blank();
                } else {
                    sb.append(l).append('\n');
                }
            }
        }
        line(EventGenerator.EVENTS_END);
    }

    /** 已有的 EVENTS 区段内容，由调用方注入，保证用户代码不被覆盖 */
    private String existingEventsBody = "";

    public CodeGenerator withExistingEvents(String body) {
        this.existingEventsBody = body == null ? "" : body;
        return this;
    }

    private void emitFields() {
        line("// ---- 控件字段 ----");
        for (WidgetNode n : model.allNodes()) {
            if (isRootSelf(n)) {
                continue;
            }
            line("private " + n.type + " " + n.name + ";");
        }
        blank();
    }

    /** 父类为 JPanel 时，this 本身就是根容器，无需额外字段 */
    private boolean isRootSelf(WidgetNode n) {
        return n == model.root && "JPanel".equals(model.superClass);
    }

    private void emitGetters() {
        line("// ---- 访问器 ----");
        for (WidgetNode n : model.allNodes()) {
            if (isRootSelf(n)) {
                continue;
            }
            line("public " + n.type + " get" + capitalize(n.name) + "() {");
            indent++;
            line("return " + n.name + ";");
            indent--;
            line("}");
        }
        blank();
    }

    private void emitConstructor() {
        line("public " + model.className + "() {");
        indent++;
        line("initComponents();");
        if ("JFrame".equals(model.superClass)) {
            line("setTitle(\"" + esc(model.title) + "\");");
            line("setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);");
            line("setContentPane(" + model.root.name + ");");
            line("setSize(" + model.width + ", " + model.height + ");");
            line("setLocationRelativeTo(null);");
        } else if ("JDialog".equals(model.superClass)) {
            line("setTitle(\"" + esc(model.title) + "\");");
            line("setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);");
            line("setContentPane(" + model.root.name + ");");
            line("setSize(" + model.width + ", " + model.height + ");");
            line("setLocationRelativeTo(null);");
        } else {
            line("setPreferredSize(new Dimension(" + model.width + ", " + model.height + "));");
        }
        indent--;
        line("}");
        blank();
    }

    private void emitMain() {
        line("public static void main(String[] args) {");
        indent++;
        line("SwingUtilities.invokeLater(() -> {");
        indent++;
        line("try {");
        indent++;
        line("UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());");
        indent--;
        line("} catch (Exception ignored) {");
        line("}");
        if ("JPanel".equals(model.superClass)) {
            line("JFrame frame = new JFrame(\"" + esc(model.title) + "\");");
            line("frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);");
            line("frame.setContentPane(new " + model.className + "());");
            line("frame.setSize(" + model.width + ", " + model.height + ");");
            line("frame.setLocationRelativeTo(null);");
            line("frame.setVisible(true);");
        } else {
            line("new " + model.className + "().setVisible(true);");
        }
        indent--;
        line("});");
        indent--;
        line("}");
        blank();
    }

    // -------------------------------------------------------- initComponents

    private void emitInitComponents() {
        line("private void initComponents() {");
        indent++;
        // 根节点的尺寸由窗体决定，不输出 setBounds
        emitNode(model.root, true, SizeMode.NONE);
        indent--;
        line("}");
        blank();
    }

    /** 子节点尺寸模式 */
    private enum SizeMode {
        /** 父容器为 null 布局：输出 setBounds */
        ABSOLUTE,
        /** 父容器用布局管理器：可给首选尺寸参考 */
        MANAGED,
        /** 父容器自己管理子组件（Tab/Scroll/Split/Menu 等）：不输出尺寸 */
        NONE
    }

    /**
     * 生成节点及其全部子孙的代码。
     *
     * @param node   当前节点
     * @param isRoot 是否为窗体根节点
     * @param mode   该节点相对父容器的尺寸模式
     */
    private void emitNode(WidgetNode node, boolean isRoot, SizeMode mode) {
        boolean rootSelf = isRoot && isRootSelf(node);
        String var = rootSelf ? "this" : node.name;

        // ---- 1) 实例化
        if (!rootSelf) {
            line(var + " = " + instantiation(node) + ";");
        }

        // ---- 2) 布局：只对真正可使用布局管理器的容器输出
        if (usesCustomLayout(node)) {
            line(containerTarget(node, var) + ".setLayout(" + layoutCode(node, var) + ");");
        }

        // ---- 3) 文本 / 标题
        emitText(node, var);

        // ---- 4) 尺寸：仅 null 布局的父容器才写 setBounds
        if (!rootSelf) {
            if (mode == SizeMode.ABSOLUTE) {
                line(var + ".setBounds(" + node.x + ", " + node.y + ", "
                        + node.w + ", " + node.h + ");");
            } else if (mode == SizeMode.MANAGED && isPreferredSizable(node)) {
                line(var + ".setPreferredSize(new Dimension(" + node.w + ", " + node.h + "));");
            }
        }

        // ---- 5) 递归生成子节点
        SizeMode childMode = childSizeMode(node);
        String childTarget = containerTarget(node, var);
        for (WidgetNode child : node.children) {
            emitNode(child, false, childMode);
        }

        // ---- 6) 挂载子节点
        for (WidgetNode child : node.children) {
            emitAdd(node, child, var, childTarget);
        }

        // ---- 7) 事件监听器注册（必须在 add 之后，add 之前也能工作，
        //         但放后面更符合直觉且避免某些容器替换组件时丢监听）
        emitEventRegistrations(node, var);
    }

    /** 生成该控件已声明事件的监听器注册语句 */
    private void emitEventRegistrations(WidgetNode node, String var) {
        if (node.events == null || node.events.isEmpty()) {
            return;
        }
        for (String methodName : node.events) {
            for (com.swingbuilder.model.EventSpec spec
                    : com.swingbuilder.model.EventSpec.forType(node.type)) {
                if (!com.swingbuilder.model.EventSpec.methodName(node.name, spec.suffix)
                        .equals(methodName)) {
                    continue;
                }
                String reg = EventGenerator.registrationLine(node, spec);
                if (reg != null) {
                    line(reg);
                }
                break;
            }
        }
    }

    private void emitText(WidgetNode node, String var) {
        if (node.text == null || node.text.isEmpty()) {
            return;
        }
        if ("JInternalFrame".equals(node.type)) {
            line(var + ".setTitle(\"" + esc(node.text) + "\");");
            line(var + ".setVisible(true);");
        } else if (supportsText(node.type)) {
            line(var + ".setText(\"" + esc(node.text) + "\");");
        }
        // JTabbedPane 的标题由 addTab 使用
    }

    private void emitAdd(WidgetNode parent, WidgetNode child, String parentVar, String parentTarget) {
        // 菜单栏特殊：直接挂到窗体
        if ("JMenuBar".equals(child.type) && model.root == parent
                && ("JFrame".equals(model.superClass) || "JDialog".equals(model.superClass))) {
            line("setJMenuBar(" + child.name + ");");
            return;
        }

        switch (parent.type) {
            case "JScrollPane":
                line(parentVar + ".setViewportView(" + child.name + ");");
                return;
            case "JTabbedPane": {
                String tab = (child.text != null && !child.text.isEmpty())
                        ? child.text : child.name;
                line(parentVar + ".addTab(\"" + esc(tab) + "\", " + child.name + ");");
                return;
            }
            case "JSplitPane": {
                int idx = parent.children.indexOf(child);
                if (idx == 0) {
                    line(parentVar + ".setLeftComponent(" + child.name + ");");
                } else if (idx == 1) {
                    line(parentVar + ".setRightComponent(" + child.name + ");");
                }
                return;
            }
            default:
                break;
        }

        if ("BorderLayout".equals(parent.layout)) {
            String region = (child.constraint == null || child.constraint.isEmpty())
                    ? "CENTER" : child.constraint;
            line(parentTarget + ".add(" + child.name + ", BorderLayout." + region + ");");
        } else if ("GridBagLayout".equals(parent.layout)) {
            // GridBagLayout 不生成约束会全部叠在 (0,0)，必须显式给出
            String gc = "gc_" + child.name;
            line("GridBagConstraints " + gc + " = new GridBagConstraints();");
            line(gc + ".gridx = " + Math.max(0, child.gridX) + ";");
            line(gc + ".gridy = " + Math.max(0, child.gridY) + ";");
            line(gc + ".gridwidth = " + Math.max(1, child.gridWidth) + ";");
            line(gc + ".gridheight = " + Math.max(1, child.gridHeight) + ";");
            if (child.gridWeightX != 0) {
                line(gc + ".weightx = " + fmt(child.gridWeightX) + ";");
            }
            if (child.gridWeightY != 0) {
                line(gc + ".weighty = " + fmt(child.gridWeightY) + ";");
            }
            line(gc + ".fill = GridBagConstraints.BOTH;");
            line(gc + ".insets = new Insets(2, 2, 2, 2);");
            line(parentTarget + ".add(" + child.name + ", " + gc + ");");
        } else if ("CardLayout".equals(parent.layout)) {
            // 卡片需要名字才能切换
            line(parentTarget + ".add(" + child.name + ", \"" + child.name + "\");");
        } else {
            line(parentTarget + ".add(" + child.name + ");");
        }
    }

    /** 数字格式化：整数不带小数点 */
    private static String fmt(double v) {
        if (v == Math.rint(v)) {
            return String.valueOf((long) v);
        }
        return String.valueOf(v);
    }

    // ---------------------------------------------------------- 容器语义

    /** 子组件应当被添加到哪个目标上（JInternalFrame 需要 getContentPane()） */
    private String containerTarget(WidgetNode node, String var) {
        if ("JInternalFrame".equals(node.type)) {
            return var + ".getContentPane()";
        }
        return var;
    }

    /**
     * 该容器是否应该生成 setLayout 调用。
     * <p>
     * JTabbedPane / JScrollPane / JSplitPane / JToolBar / JMenuBar / JMenu /
     * JPopupMenu / JViewport / Box 内部布局由自身管理，强行 setLayout(null)
     * 会破坏其滚动条、分页、分隔条等结构，因此排除。
     */
    private boolean usesCustomLayout(WidgetNode node) {
        if (!WidgetSpec.of(node.type).container) {
            return false;
        }
        switch (node.type) {
            case "JTabbedPane":
            case "JScrollPane":
            case "JSplitPane":
            case "JToolBar":
            case "JMenuBar":
            case "JMenu":
            case "JPopupMenu":
            case "JViewport":
            case "Box":
                return false;
            default:
                return true;
        }
    }

    /** 该容器如何确定子节点尺寸 */
    private SizeMode childSizeMode(WidgetNode node) {
        switch (node.type) {
            case "JTabbedPane":
            case "JScrollPane":
            case "JSplitPane":
            case "JToolBar":
            case "JMenuBar":
            case "JMenu":
            case "JPopupMenu":
            case "JViewport":
            case "Box":
                return SizeMode.NONE;
            default:
                break;
        }
        if ("null".equals(node.layout)) {
            return SizeMode.ABSOLUTE;
        }
        return SizeMode.MANAGED;
    }

    /** 布局管理器下是否需要给首选尺寸参考 */
    private boolean isPreferredSizable(WidgetNode node) {
        switch (node.type) {
            case "JLabel":
            case "JButton":
            case "JCheckBox":
            case "JRadioButton":
            case "JToggleButton":
            case "JTextField":
            case "JPasswordField":
            case "JFormattedTextField":
            case "JComboBox":
            case "JSpinner":
            case "JProgressBar":
            case "JSlider":
            case "JTextArea":
            case "JTable":
            case "JTree":
            case "JList":
            case "JScrollPane":
            case "JPanel":
                return true;
            default:
                return false;
        }
    }

    // ------------------------------------------------------------------ 工具

    private String instantiation(WidgetNode n) {
        switch (n.type) {
            case "JList":
                return "new JList<>()";
            case "JComboBox":
                return "new JComboBox<>()";
            case "Box":
                return "new Box(BoxLayout.X_AXIS)";
            default:
                return "new " + n.type + "()";
        }
    }

    /**
     * 生成布局管理器构造表达式。
     *
     * @param node   使用该布局的容器节点（用于取 layout 参数与 BoxLayout 的目标引用）
     * @param var    该容器在代码中的变量名。BoxLayout 必须绑定到容器自身，
     *               不能写死 this，否则子容器会绑到窗体上，运行时抛
     *               IllegalArgumentException: BoxLayout can't be shared
     */
    private String layoutCode(WidgetNode node, String var) {
        String layout = node.layout;
        if (layout == null || "null".equals(layout)) {
            return "null";
        }
        switch (layout) {
            case "BorderLayout":
                return "new BorderLayout()";
            case "FlowLayout": {
                String align = "center";
                if ("left".equals(node.flowAlign)) {
                    align = "FlowLayout.LEFT";
                } else if ("right".equals(node.flowAlign)) {
                    align = "FlowLayout.RIGHT";
                } else {
                    align = "FlowLayout.CENTER";
                }
                return "new FlowLayout(" + align + ")";
            }
            case "GridLayout": {
                int rows = Math.max(1, node.gridRows);
                int cols = Math.max(1, node.gridCols);
                return "new GridLayout(" + rows + ", " + cols + ")";
            }
            case "CardLayout":
                return "new CardLayout()";
            case "BoxLayout": {
                boolean xAxis = "X".equals(node.boxAxis);
                return "new BoxLayout(" + var + ", BoxLayout."
                        + (xAxis ? "X_AXIS" : "Y_AXIS") + ")";
            }
            case "GridBagLayout":
                return "new GridBagLayout()";
            default:
                return "null";
        }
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
            case "JFormattedTextField":
            case "JTextArea":
            case "JTextPane":
            case "JEditorPane":
            case "JMenu":
            case "JMenuItem":
            case "JCheckBoxMenuItem":
            case "JRadioButtonMenuItem":
                return true;
            default:
                return false;
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    b.append(c);
            }
        }
        return b.toString();
    }

    private void line(String s) {
        for (int i = 0; i < indent; i++) {
            sb.append("    ");
        }
        sb.append(s).append('\n');
    }

    private void blank() {
        sb.append('\n');
    }
}