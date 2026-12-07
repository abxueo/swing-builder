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
        // 构造器里可能调用 applyStyle()，方法体也必须一起产出，
        // 否则增量同步后会变成"调用了不存在的方法"，编译不过。
        if (g.wantsPalette()) {
            g.emitApplyStyle();
        }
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
        // 与另两条路径保持一致：构造器在这里，样式方法也跟着走，
        // 避免出现"调用了 applyStyle() 却没有这个方法"。
        g.emitConstructor();
        if (g.wantsPalette()) {
            g.emitApplyStyle();
        }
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
        // 非默认样式才生成配色方法（默认样式不产生任何额外代码）
        if (wantsPalette()) {
            emitApplyStyle();
        }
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
        // 按钮组字段：同组共用一份 ButtonGroup，单选框才能互斥
        java.util.List<String> groups = collectGroups();
        if (!groups.isEmpty()) {
            blank();
            line("// ---- 按钮组 ----");
            for (String g : groups) {
                line("private ButtonGroup " + WidgetNode.groupVarName(g) + ";");
            }
        }
        blank();
    }

    /** 收集所有被用到的按钮组名（去重、保持出现顺序） */
    private java.util.List<String> collectGroups() {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        for (WidgetNode n : model.allNodes()) {
            // 只收集单选框：复选框一旦进 ButtonGroup 就不能多选了
            if (WidgetNode.usesButtonGroup(n.type) && n.groupName != null
                    && !n.groupName.trim().isEmpty()) {
                set.add(n.groupName.trim());
            }
        }
        return new java.util.ArrayList<>(set);
    }

    /** 某个组里按出现顺序排列的成员 */
    private java.util.List<WidgetNode> membersOf(String groupName) {
        java.util.List<WidgetNode> out = new java.util.ArrayList<>();
        String g = groupName == null ? "" : groupName.trim();
        if (g.isEmpty()) {
            return out;
        }
        for (WidgetNode n : model.allNodes()) {
            // 同样只认单选框，复选框不参与 ButtonGroup
            if (WidgetNode.usesButtonGroup(n.type) && g.equals(
                    n.groupName == null ? "" : n.groupName.trim())) {
                out.add(n);
            }
        }
        return out;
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
        emitSafeFontHelpers();
        emitTableSpanSupport();
        line("public " + model.className + "() {");
        indent++;
        line("initComponents();");
        // 非默认样式才生成配色代码，默认样式保持原样
        if (wantsPalette()) {
            line("applyStyle();");
        }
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

    /**
     * 是否需要生成配色代码。
     * <p>
     * 只有非默认样式才需要——默认样式完全交给 Look and Feel，
     * 这样已有项目重新生成后代码不会有任何变化。
     */
    private boolean wantsPalette() {
        return !"system".equals(model.style().id);
    }

    /**
     * 生成 applyStyle()：按当前样式的调色板设置容器与文字颜色。
     * <p>
     * 为什么不逐个控件设色：那样代码会长得没法看，而且用户之后新增
     * 控件就漏掉了。这里从根容器往下递归，一次性覆盖所有子组件。
     */
    private void emitApplyStyle() {
        com.swingbuilder.model.UiStyle st = model.style();
        blank();
        line("private void applyStyle() {");
        indent++;
        line("Color bg = new Color(0x" + hex(st.backgroundRgb) + ");");
        line("Color surface = new Color(0x" + hex(st.surfaceRgb) + ");");
        line("Color fg = new Color(0x" + hex(st.textRgb) + ");");
        line("Color accent = new Color(0x" + hex(st.accentRgb) + ");");
        line("Font baseFont = new Font(\"SansSerif\", Font.PLAIN, "
                + st.fontSize + ");");
        blank();
        line("if (getContentPane() instanceof JComponent) {");
        indent++;
        line("((JComponent) getContentPane()).setBackground(bg);");
        indent--;
        line("}");
        line("applyStyleRecursive(" + model.root.name + ", bg, surface, fg,"
                + " accent, baseFont);");
        indent--;
        line("}");
        blank();

        line("private void applyStyleRecursive(Container c, Color bg,"
                + " Color surface,");
        line("        Color fg, Color accent, Font f) {");
        indent++;
        line("if (c instanceof JComponent) {");
        indent++;
        line("((JComponent) c).setFont(f);");
        indent--;
        line("}");
        line("for (Component comp : c.getComponents()) {");
        indent++;
        line("if (comp instanceof JButton || comp instanceof JToggleButton) {");
        indent++;
        line("((JComponent) comp).setBackground(accent);");
        indent--;
        line("} else if (comp instanceof JTextField"
                + " || comp instanceof JTextArea");
        line("        || comp instanceof JComboBox || comp instanceof JList");
        line("        || comp instanceof JTable || comp instanceof JSpinner) {");
        indent++;
        line("((JComponent) comp).setBackground(surface);");
        indent--;
        line("} else if (comp instanceof Container) {");
        indent++;
        line("((Container) comp).setBackground(bg);");
        indent--;
        line("}");
        line("if (comp instanceof JComponent) {");
        indent++;
        line("((JComponent) comp).setForeground(fg);");
        line("((JComponent) comp).setFont(f);");
        indent--;
        line("}");
        line("if (comp instanceof Container) {");
        indent++;
        line("applyStyleRecursive((Container) comp, bg, surface, fg,"
                + " accent, f);");
        indent--;
        line("}");
        indent--;
        line("}");
        indent--;
        line("}");
    }

    /** 整数转 6 位十六进制，用于生成 Color 常量 */
    private static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    private void emitMain() {
        // 样式决定这里写哪种 Look and Feel。
        // 默认样式（system）保持原来一模一样的三行，不改变已有项目的行为。
        com.swingbuilder.model.UiStyle style = model.style();

        line("public static void main(String[] args) {");
        indent++;
        line("SwingUtilities.invokeLater(() -> {");
        indent++;
        line("try {");
        indent++;
        line("UIManager.setLookAndFeel(" + style.lookAndFeelExpression() + ");");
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
        // 按钮组要在按钮实例化之前建好，之后往里 add 即可
        emitButtonGroups();
        // 根节点的尺寸由窗体决定，不输出 setBounds
        emitNode(model.root, true, SizeMode.NONE);
        // 所有控件都已实例化，此时再注册按钮组成员
        emitButtonGroupMembers();
        indent--;
        line("}");
        blank();
    }

    /**
     * 生成按钮组的初始化与成员注册。
     * <p>
     * 顺序很关键：ButtonGroup 必须先 new 出来，成员按钮再 add 进去，
     * 否则单选框之间不会互斥——每个都能独立选中，正是之前的表现。
     */
    private void emitButtonGroups() {
        java.util.List<String> groups = collectGroups();
        if (groups.isEmpty()) {
            return;
        }
        // 这里只负责把组建出来。成员注册必须等所有控件都 new 完
        // 再做——否则 add 进去的是 null，单选框依然不会互斥。
        for (String g : groups) {
            line(WidgetNode.groupVarName(g) + " = new ButtonGroup();");
        }
        blank();
    }

    /** 把所有组成员注册到各自的 ButtonGroup（在控件实例化之后调用） */
    private void emitButtonGroupMembers() {
        boolean any = false;
        for (String g : collectGroups()) {
            String var = WidgetNode.groupVarName(g);
            java.util.List<WidgetNode> members = membersOf(g);
            if (members.size() < 2) {
                // 只有一个成员时分组没有意义，不生成噪声代码
                continue;
            }
            for (WidgetNode m : members) {
                line(var + ".add(" + m.name + ");");
            }
            any = true;
        }
        if (any) {
            blank();
        }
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

        // ---- 3.5) 文字样式（字体/颜色/对齐）
        //      未配置时一行都不生成，保证老项目代码不变
        emitTextStyle(node, var);

        // ---- 3.6) 表格：列宽 / 行高 / 合并
        emitTableConfig(node, var);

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

    /**
     * 生成控件文字样式代码。
     * <p>
     * 三项独立判断，没配的就不写：
     * 字体（family/size/style 任一非默认）、颜色、对齐。
     * 全部未配置时**不产生任何代码**，与没有这个功能时完全一致。
     */
    /** 是否有控件需要"取当前字体"的兜底逻辑 */
    private boolean needsSafeFont() {
        // 只要有任何控件配了字体相关属性，就需要 safeFont
        // （即便字体名和字号都写了，也要过"中文能否显示"这一关）
        for (WidgetNode n : model.allNodes()) {
            com.swingbuilder.model.TextStyle ts = n.textStyle;
            if (ts != null && ts.hasFont()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 生成两个安全取字体的静态方法。
     * <p>
     * 只有真的用到时才生成，避免给不需要的项目塞多余代码。
     * 逻辑：先看控件自己的字体，为空则回退到 UIManager 的默认字体，
     * 再为空则用硬编码的兜底值——三层保证不会 NPE。
     */
    /**
     * 生成一个统一的字体构造方法，供所有 setFont 调用。
     * <p>
     * 解决三类跨机器问题：
     * <ol>
     *   <li><b>中文变方块</b>：字体名可能指向 Arial / Times New Roman
     *       这类不含中文字形的西文字体。方法内会用 {@code canDisplay('中')}
     *       实测，不行就回退到系统的中文字体。</li>
     *   <li><b>字体名不存在</b>：换一台机器没有该字体时，回退到逻辑字体
     *       Dialog（带中文回退）。</li>
     *   <li><b>取不到默认字体</b>：控件或 UIManager 的字体为 null 时给出
     *       硬兜底，避免 NPE 中断界面初始化。</li>
     * </ol>
     * 返回 {@code FontUIResource} 而非普通 Font —— 这是 Swing 的字体约定，
     * 某些 Look and Feel 只认这个类型。
     */
    /**
     * 生成表格合并所需的支持方法。
     * <p>
     * 标准 JTable 不支持单元格合并，必须在 prepareRenderer 里
     * 手工把渲染组件的尺寸放大到跨行跨列的范围，并让它覆盖住
     * 被合并的邻居格子。这里生成一个静态方法，在 initComponents
     * 里对每个带合并的表格调用一次。
     */
    private void emitTableSpanSupport() {
        boolean need = false;
        for (WidgetNode n : model.allNodes()) {
            if (n.hasTableData() && !n.table.merges.isEmpty()) {
                need = true;
            }
        }
        if (!need) {
            return;
        }
        line("/**");
        line(" * 让 JTable 按 sheetLib 的合并信息显示跨行跨列单元格。");
        line(" *");
        line(" * JTable 原生不支持合并，这里是标准做法：在 prepareRenderer");
        line(" * 里判断当前格是否落在某个合并区域内，若是则把渲染组件");
        line(" * 的尺寸扩展到整个合并范围。");
        line(" */");
        line("private static void sbApplySpans(JTable table) {");
        indent++;
        line("Object prop = table.getClientProperty(\"sb.spans\");");
        line("if (!(prop instanceof int[][])) {");
        indent++;
        line("return;");
        indent--;
        line("}");
        line("final int[][] spans = (int[][]) prop;");
        line("table.setDefaultRenderer(Object.class, new javax.swing.table.");
        line("        DefaultTableCellRenderer() {");
        indent++;
        line("private static final long serialVersionUID = 1L;");
        line("");
        line("@Override");
        line("public java.awt.Component getTableCellRendererComponent(");
        line("        JTable t, Object value, boolean selected, boolean focus,");
        line("        int row, int col) {");
        indent++;
        line("int[] hit = null;");
        line("boolean inside = false;");
        line("for (int[] s : spans) {");
        indent++;
        line("int r2 = s[0] + s[2] - 1;");
        line("int c2 = s[1] + s[3] - 1;");
        line("if (row >= s[0] && row <= r2 && col >= s[1] && col <= c2) {");
        indent++;
        line("inside = true;");
        line("if (row == s[0] && col == s[1]) {");
        indent++;
        line("hit = s;");
        indent--;
        line("}");
        line("break;");
        indent--;
        line("}");
        indent--;
        line("}");
        line("if (inside && hit == null) {");
        indent++;
        line("// 被合并覆盖的格子：返回一个不可见的零尺寸组件");
        line("javax.swing.JLabel blank = new javax.swing.JLabel();");
        line("blank.setOpaque(true);");
        line("blank.setBackground(t.getBackground());");
        line("blank.setPreferredSize(new java.awt.Dimension(0, 0));");
        line("return blank;");
        indent--;
        line("}");
        line("javax.swing.JLabel c = (javax.swing.JLabel) super");
        line("        .getTableCellRendererComponent(t, value, selected, focus,");
        line("                row, col);");
        line("if (hit != null) {");
        indent++;
        line("int w = 0, h = 0;");
        line("for (int k = 0; k < hit[3]; k++) {");
        indent++;
        line("w += t.getColumnModel().getColumn(hit[1] + k).getWidth();");
        indent--;
        line("}");
        line("for (int k = 0; k < hit[2]; k++) {");
        indent++;
        line("h += t.getRowHeight(hit[0] + k);");
        indent--;
        line("}");
        line("c.setPreferredSize(new java.awt.Dimension(w, h));");
        line("c.setBorder(javax.swing.BorderFactory.createMatteBorder(");
        line("        0, 0, 1, 1, t.getGridColor()));");
        indent--;
        line("}");
        line("return c;");
        indent--;
        line("}");
        indent--;
        line("});");
        indent--;
        line("}");
        blank();
    }

    private void emitSafeFontHelpers() {
        if (!needsSafeFont()) {
            return;
        }
        line("/**");
        line(" * 构造一个安全可用的字体。");
        line(" *");
        line(" * @param c      目标控件，用于取「当前字体」作为默认");
        line(" * @param family 期望的字体名，null 表示沿用控件当前字体");
        line(" * @param style  字形（Font.PLAIN / BOLD / ITALIC 及组合）");
        line(" * @param size   字号，<=0 表示沿用当前字号");
        line(" */");
        line("private static java.awt.Font safeFont(javax.swing.JComponent c,");
        line("        String family, int style, int size) {");
        indent++;
        line("java.awt.Font cur = c.getFont();");
        line("if (cur == null) {");
        indent++;
        line("cur = UIManager.getFont(\"Label.font\");");
        indent--;
        line("}");
        line("String fam = (family != null && !family.isEmpty())");
        line("        ? family");
        line("        : (cur != null ? cur.getName() : \"Dialog\");");
        line("int sz = size > 0 ? size : (cur != null ? cur.getSize() : 12);");
        line("java.awt.Font f = new java.awt.Font(fam, style, sz);");
        // 关键：字体显示不了中文时回退
        line("if (!f.canDisplay('中')) {");
        indent++;
        line("f = new java.awt.Font(fallbackChineseFamily(fam), style, sz);");
        indent--;
        line("}");
        line("return new javax.swing.plaf.FontUIResource(f);");
        indent--;
        line("}");
        blank();
        line("/**");
        line(" * 找一个能显示中文的字体名。");
        line(" *");
        line(" * 优先用原字体的族名（Arial 在部分系统上族名会映射到");
        line(" * 带中文的替代字体），不行再逐个试常见中文字体，");
        line(" * 最后退回带中文回退的逻辑字体 Dialog。");
        line(" */");
        line("private static String fallbackChineseFamily(String preferred) {");
        indent++;
        line("java.awt.Font probe = new java.awt.Font(preferred,");
        line("        java.awt.Font.PLAIN, 12);");
        line("String family = probe.getFamily();");
        line("if (!family.equals(preferred)");
        line("        && new java.awt.Font(family, java.awt.Font.PLAIN, 12)");
        line("                .canDisplay('中')) {");
        indent++;
        line("return family;");
        indent--;
        line("}");
        line("String[] candidates = {");
        line("    \"Microsoft YaHei\", \"SimSun\", \"SimHei\",");
        line("    \"PingFang SC\", \"Hiragino Sans GB\",");
        line("    \"Noto Sans CJK SC\", \"WenQuanYi Micro Hei\",");
        line("    \"SansSerif\", \"Dialog\"");
        line("};");
        line("for (String name : candidates) {");
        indent++;
        line("java.awt.Font f = new java.awt.Font(name,");
        line("        java.awt.Font.PLAIN, 12);");
        line("if (f.canDisplay('中')) {");
        indent++;
        line("return name;");
        indent--;
        line("}");
        indent--;
        line("}");
        line("return \"Dialog\";");
        indent--;
        line("}");
        blank();
    }

    private void emitTextStyle(WidgetNode node, String var) {
        com.swingbuilder.model.TextStyle ts = node.textStyle;
        if (ts == null || ts.isEmpty()) {
            return;
        }

        // ---- 字体：三项要一起给出，因为 Font 是一个整体对象。
        // 用户只改了字号时，字体名与字号取"当前默认值"。
        //
        // 这里不能直接写 var.getFont().getName()：某些控件或某些 L&F 下
        // getFont() 可能返回 null（UI 尚未初始化、自定义组件等），
        // 那样 initComponents() 会抛 NPE 并中断，整个界面空白 ——
        // 表现为"默认字体不显示"。所以统一走一个安全取值方法。
        if (ts.hasFont()) {
            // 统一走 safeFont：它负责
            //   1. 字体名留空时取控件当前字体
            //   2. 该字体显示不了中文时，回退到能显示中文的字体
            //   3. 返回 FontUIResource，符合 Swing 的字体约定
            // 直接 new Font("Arial", ...) 在中文环境下会画出方块，
            // 这在换一台机器/换一个 JDK 后尤其容易暴露。
            String family = (ts.fontFamily == null || ts.fontFamily.isEmpty())
                    ? "null"
                    : "\"" + escFont(ts.fontFamily) + "\"";
            String size = ts.fontSize > 0
                    ? String.valueOf(ts.fontSize)
                    : "-1";
            line(var + ".setFont(safeFont(" + var + ", " + family
                    + ", " + fontStyleCode(ts) + ", " + size + "));");
        }

        // ---- 颜色
        if (ts.hasColor()) {
            line(var + ".setForeground(new Color(0x"
                    + String.format("%06X", ts.colorRgb & 0xFFFFFF) + "));");
        }

        // ---- 对齐：只有支持水平对齐的控件才生成
        if (ts.hasAlign() && supportsAlign(node.type)) {
            line(var + ".setHorizontalAlignment(" + alignCode(ts.align) + ");");
        }
    }

    /**
     * 生成"取控件当前字体名"的安全表达式。
     * <p>
     * 生成的是带兜底的调用，而不是裸的 {@code c.getFont().getName()}：
     * 后者在 getFont() 返回 null 时会 NPE，导致 initComponents() 中断、
     * 界面渲染不出来（用户看到的"默认字体不显示"）。
     */
    private static String safeFontFamily(String var) {
        return "fontFamilyOf(" + var + ")";
    }

    /** 生成"取控件当前字号"的安全表达式 */
    private static String safeFontSize(String var) {
        return "fontSizeOf(" + var + ")";
    }

    /** 生成 Font 样式常量表达式 */
    private static String fontStyleCode(com.swingbuilder.model.TextStyle ts) {
        if (ts.bold && ts.italic) {
            return "Font.BOLD | Font.ITALIC";
        }
        if (ts.bold) {
            return "Font.BOLD";
        }
        if (ts.italic) {
            return "Font.ITALIC";
        }
        return "Font.PLAIN";
    }

    /** 生成 Swing 水平对齐常量表达式 */
    private static String alignCode(String align) {
        if ("left".equals(align)) {
            return "SwingConstants.LEFT";
        }
        if ("right".equals(align)) {
            return "SwingConstants.RIGHT";
        }
        return "SwingConstants.CENTER";
    }

    /** 字体名需要转义，避免用户输入引号导致生成代码非法 */
    private static String escFont(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 是否支持 setHorizontalAlignment。
     * <p>
     * 这些类的公共父类/接口才有这个方法，其它控件调了会编译不过。
     */
    private static boolean supportsAlign(String type) {
        switch (type) {
            case "JLabel":
            case "JTextField":
            case "JPasswordField":
            case "JFormattedTextField":
            case "JTextArea":
            case "JButton":
            case "JToggleButton":
            case "JCheckBox":
            case "JRadioButton":
            case "JTabbedPane":
                return true;
            default:
                return false;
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
        // 表格有真实数据时优先按数据生成。
        // 这个判断必须在 items 之外：表格数据不依赖 items，
        // 放在里面会导致"配了表格数据却生成空 JTable"。
        if ("JTable".equals(n.type) && n.hasTableData()) {
            return tableInstantiation(n);
        }
        // 有选项内容时直接构造出带条目的实例，比再补 addItem 更简洁
        if (n.items != null && !n.items.isEmpty()) {
            if ("JComboBox".equals(n.type)) {
                return "new JComboBox<>(new String[]{" + itemsArray(n) + "})";
            }
            if ("JList".equals(n.type)) {
                return "new JList<>(new String[]{" + itemsArray(n) + "})";
            }
            if ("JTable".equals(n.type)) {
                // 没有真实数据时退回旧行为：
                // 把 items 当列名 + 3 行空数据占位
                StringBuilder cols = new StringBuilder();
                StringBuilder blank = new StringBuilder();
                for (int i = 0; i < n.items.size(); i++) {
                    if (i > 0) {
                        cols.append(", ");
                        blank.append(", ");
                    }
                    cols.append('"').append(esc(n.items.get(i))).append('"');
                    blank.append("\"\"");
                }
                return "new JTable(new Object[][]{"
                        + "{" + blank + "}, {" + blank + "}, {" + blank + "}"
                        + "}, new Object[]{" + cols + "})";
            }
        }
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

    // ------------------------------------------------------------ 表格

    /**
     * 生成带真实数据的 JTable 构造。
     * <p>
     * 输出形如：
     * <pre>
     * new JTable(new Object[][]{{"a","b"},{"c","d"}}, new Object[]{"列1","列2"})
     * </pre>
     * 二维数组字面量比"先建 Model 再 setValueAt"更短，
     * 且与用户手写表格的习惯一致。
     */
    private String tableInstantiation(WidgetNode n) {
        StringBuilder rows = new StringBuilder();
        for (int r = 0; r < n.table.rowCount(); r++) {
            if (r > 0) {
                rows.append(", ");
            }
            rows.append('{');
            for (int c = 0; c < n.table.colCount(); c++) {
                if (c > 0) {
                    rows.append(", ");
                }
                rows.append('"').append(esc(n.table.get(r, c))).append('"');
            }
            rows.append('}');
        }
        StringBuilder cols = new StringBuilder();
        for (int c = 0; c < n.table.colCount(); c++) {
            if (c > 0) {
                cols.append(", ");
            }
            cols.append('"').append(esc(n.table.columns.get(c))).append('"');
        }
        return "new JTable(new Object[][]{" + rows + "}, new Object[]{"
                + cols + "})";
    }

    /**
     * 生成表格的列宽、行高与合并代码。
     * <p>
     * 合并用 Swing 的 {@code setSpan}，但那个方法要求表格有
     * UI 支持（默认 JTable 的 TableUI 不实现），所以这里改用
     * {@code setRowHeight} + {@code getColumnModel().setColumnMargin(0)}
     * 之外，还需要在 addNotify 之后调用。
     * <p>
     * 为了兼容性，合并改用 {@code JTable#getCellRect} 无法做到，
     * 因此采用官方推荐的 {@code setSpan} —— 它在 {@code javax.swing.JTable}
     * 上是 public 方法，只要 UI 实现了 {@code TableUI} 就可以工作。
     * 这里直接调用，不做额外判断。
     */
    private void emitTableConfig(WidgetNode n, String var) {
        if (!n.hasTableData()) {
            return;
        }
        // 列宽：逐列 setPreferredWidth，并关掉自动拉伸，
        // 否则 JTable 会按容器宽度重新分配，用户设的宽度失效
        if (!n.table.colWidths.isEmpty()) {
            line(var + ".setAutoResizeMode(JTable.AUTO_RESIZE_OFF);");
        }
        for (int c = 0; c < n.table.colWidths.size(); c++) {
            line(var + ".getColumnModel().getColumn(" + c
                    + ").setPreferredWidth(" + n.table.colWidths.get(c) + ");");
        }
        // 行高
        line(var + ".setRowHeight(" + n.table.rowHeight + ");");

        // 合并
        //
        // 注意：标准 JTable 没有 setSpan 方法（那是部分 TableUI 的私有能力），
        // 所以这里不能直接调 setSpan。改成把合并区域写进一个 int[][] 数组，
        // 并让表格的渲染器按它合并显示——见 emitSpanRenderer。
        if (!n.table.merges.isEmpty()) {
            StringBuilder spans = new StringBuilder();
            for (com.swingbuilder.model.TableData.Merge m : n.table.merges) {
                if (spans.length() > 0) {
                    spans.append(", ");
                }
                spans.append('{').append(m.row).append(", ").append(m.col)
                        .append(", ").append(m.rowSpan).append(", ")
                        .append(m.colSpan).append('}');
            }
            line(var + ".putClientProperty(\"sb.spans\", new int[][]{"
                    + spans + "});");
        }
        emitTableSupport(n, var);
    }

    /**
     * 生成表格合并的支持代码：一个渲染器 + 一个滚动面板包装。
     * <p>
     * 标准 JTable 不提供单元格合并，要实现得靠
     * {@code prepareRenderer} 里按跨度调整组件尺寸。这里生成一个
     * 静态辅助方法，在 initComponents 之后对表格调用一次即可激活合并。
     */
    private void emitTableSupport(WidgetNode n, String var) {
        if (!n.hasTableData() || n.table.merges.isEmpty()) {
            return;
        }
        line("sbApplySpans(" + var + ");");
    }

    /** 把选项列表转成 Java 字符串数组字面量的内容部分 */
    private static String itemsArray(WidgetNode n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.items.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append('"').append(esc(n.items.get(i))).append('"');
        }
        return sb.toString();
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