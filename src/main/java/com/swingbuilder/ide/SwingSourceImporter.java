package com.swingbuilder.ide;

import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从普通 Swing 源码反推设计模型（「识别为设计文件」）。
 * <p>
 * 这不是完整 Java 解析器，只针对 <b>Swing 界面的常见写法</b>做结构化提取：
 * <pre>
 *   private JButton okButton;
 *   okButton = new JButton();
 *   okButton.setText("确定");
 *   okButton.setBounds(10, 20, 80, 30);
 *   mainPanel.add(okButton);
 * </pre>
 * 覆盖范围与局限都写在这里，便于日后判断能否识别某个文件：
 * <ul>
 *   <li>支持：字段声明 + 构造 + setText/setBounds/setBounds 式定位 + add 归属</li>
 *   <li>支持：嵌套面板（通过 add 关系建树）</li>
 *   <li>不支持：布局管理器算出的最终坐标（只记录 setBounds 里的值，
 *       没有的就是 0；之后可用「整理布局」重新排）</li>
 *   <li>不支持：动态创建的控件（循环里 new、按条件 new）</li>
 * </ul>
 * 识别不出任何控件时返回 null，调用方据此提示用户。
 */
public final class SwingSourceImporter {

    private SwingSourceImporter() {
    }

    /** 字段声明： private JButton okButton; */
    private static final Pattern FIELD = Pattern.compile(
            "^\\s*(?:private|protected|public)?\\s*(?:final\\s+)?"
                    // 允许泛型参数，如 JComboBox<String>、JList<Object>
                    + "(J[A-Za-z0-9_]+|Box)\\s*(?:<[^>]*>)?\\s+"
                    + "([A-Za-z_$][A-Za-z0-9_$]*)\\s*;",
            Pattern.MULTILINE);

    /** 实例化： okButton = new JButton(...) */
    private static final Pattern NEW = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*new\\s+(J[A-Za-z0-9_]+|Box)\\s*\\(");

    /** setText("...") */
    private static final Pattern SET_TEXT = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.setText\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");

    /** setTitle("...") */
    private static final Pattern SET_TITLE = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.setTitle\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\)");

    /** setBounds(x, y, w, h) */
    private static final Pattern SET_BOUNDS = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.setBounds\\(\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*,"
                    + "\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*\\)");

    /** setPreferredSize(new Dimension(w, h)) */
    private static final Pattern SET_PREF = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.setPreferredSize\\(\\s*new\\s+Dimension\\(\\s*"
                    + "(-?\\d+)\\s*,\\s*(-?\\d+)\\s*\\)\\s*\\)");

    /** 容器.add(comp) 或 add(comp, 约束) */
    private static final Pattern ADD = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.add\\(\\s*([A-Za-z_$][A-Za-z0-9_$]*)\\s*[,)]");

    /** setLayout(new XxxLayout()) */
    private static final Pattern SET_LAYOUT = Pattern.compile(
            "([A-Za-z_$][A-Za-z0-9_$]*)\\.setLayout\\(\\s*new\\s+([A-Za-z0-9_.]+)\\s*\\(");

    /** 类声明：取类名与父类 */
    private static final Pattern CLASS = Pattern.compile(
            "class\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s+extends\\s+(J[A-Za-z0-9_]+)");

    /** 窗体尺寸 */
    private static final Pattern SET_SIZE = Pattern.compile(
            "setSize\\(\\s*(-?\\d+)\\s*,\\s*(-?\\d+)\\s*\\)");

    /** JComboBox/JList 的选项数组 */
    private static final Pattern ITEMS = Pattern.compile(
            "new\\s+(?:JComboBox|JList)\\s*<>\\s*\\(\\s*new\\s+String\\[\\]\\s*\\{([^}]*)\\}");

    /**
     * 解析源码为设计模型。
     *
     * @param source        .java 文件全文
     * @param fallbackClass 取不到类名时的兜底类名
     * @return 模型；识别不到任何控件时返回 null
     */
    public static FormModel parse(String source, String fallbackClass) {
        if (source == null || source.isEmpty()) {
            return null;
        }

        // ---- 1) 先把所有"字段名 -> 类型"记下来
        Map<String, String> types = new LinkedHashMap<>();
        Matcher fm = FIELD.matcher(source);
        while (fm.find()) {
            types.put(fm.group(2), fm.group(1));
        }
        // new 语句里的类型更可靠（有些字段没声明在外层）
        Matcher nm = NEW.matcher(source);
        while (nm.find()) {
            types.put(nm.group(1), nm.group(2));
        }
        // 去掉明显不是控件的（如 frame）
        types.keySet().removeIf(n -> "frame".equals(n) || "this".equals(n));

        if (types.isEmpty()) {
            return null;
        }

        // ---- 2) 建节点
        Map<String, WidgetNode> nodes = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : types.entrySet()) {
            WidgetNode n = new WidgetNode(e.getValue(), e.getKey());
            nodes.put(e.getKey(), n);
        }

        // ---- 3) 填充属性
        applyText(source, SET_TEXT, nodes, true);
        applyText(source, SET_TITLE, nodes, true);
        applyBounds(source, nodes);
        applyPrefSize(source, nodes);
        applyLayouts(source, nodes);
        applyItems(source, nodes);

        // ---- 4) 用 add 关系建树
        WidgetNode root = buildTree(source, nodes);
        if (root == null) {
            return null;
        }

        // ---- 5) 组装模型
        FormModel m = new FormModel();
        String cls = fallbackClass;
        Matcher cm = CLASS.matcher(source);
        if (cm.find()) {
            cls = cm.group(1);
        }
        m.className = cls == null || cls.isEmpty() ? "ImportedForm" : cls;
        m.superClass = classifySuper(source);
        m.packageName = readPackage(source);

        Matcher sm = SET_SIZE.matcher(source);
        if (sm.find()) {
            m.width = parseInt(sm.group(1), 800);
            m.height = parseInt(sm.group(2), 600);
        } else {
            m.width = root.w > 0 ? root.w : 800;
            m.height = root.h > 0 ? root.h : 600;
        }
        m.title = cls == null ? "" : cls;
        m.root = root;
        root.w = m.width;
        root.h = m.height;
        root.layout = "null";
        m.styleId = "system";
        return m;
    }

    // ------------------------------------------------------------ 属性

    private static void applyText(String source, Pattern p,
                                  Map<String, WidgetNode> nodes,
                                  boolean decodeEscapes) {
        Matcher m = p.matcher(source);
        while (m.find()) {
            WidgetNode n = nodes.get(m.group(1));
            if (n != null) {
                n.text = decodeEscapes ? unescape(m.group(2)) : m.group(2);
            }
        }
    }

    private static void applyBounds(String source, Map<String, WidgetNode> nodes) {
        Matcher m = SET_BOUNDS.matcher(source);
        while (m.find()) {
            WidgetNode n = nodes.get(m.group(1));
            if (n != null) {
                n.x = parseInt(m.group(2), 0);
                n.y = parseInt(m.group(3), 0);
                n.w = parseInt(m.group(4), 100);
                n.h = parseInt(m.group(5), 30);
            }
        }
    }

    private static void applyPrefSize(String source, Map<String, WidgetNode> nodes) {
        Matcher m = SET_PREF.matcher(source);
        while (m.find()) {
            WidgetNode n = nodes.get(m.group(1));
            if (n != null && n.w <= 0) {
                n.w = parseInt(m.group(2), 100);
                n.h = parseInt(m.group(3), 30);
            }
        }
    }

    private static void applyLayouts(String source, Map<String, WidgetNode> nodes) {
        Matcher m = SET_LAYOUT.matcher(source);
        while (m.find()) {
            WidgetNode n = nodes.get(m.group(1));
            String lf = m.group(2);
            if (n == null) {
                continue;
            }
            // 只保留我们支持的几种；其它一律当 null 布局，
            // 免得识别出一个设计器不认识的布局名导致后续报错
            if (lf.contains("BorderLayout")) {
                n.layout = "BorderLayout";
            } else if (lf.contains("FlowLayout")) {
                n.layout = "FlowLayout";
            } else if (lf.contains("GridLayout")) {
                n.layout = "GridLayout";
            } else if (lf.contains("GridBagLayout")) {
                n.layout = "GridBagLayout";
            } else if (lf.contains("BoxLayout")) {
                n.layout = "BoxLayout";
            } else if (lf.contains("CardLayout")) {
                n.layout = "CardLayout";
            } else if (lf.contains("null")) {
                n.layout = "null";
            }
        }
    }

    private static void applyItems(String source, Map<String, WidgetNode> nodes) {
        Matcher m = ITEMS.matcher(source);
        while (m.find()) {
            String body = m.group(1);
            // 数组紧跟在这个控件的 new 之后，所以往前找最近的
            // 「name = new」（注意 NEW 正则要求含 new 关键字，
            // 单看赋值号是匹配不到的）
            int start = Math.max(0, m.start() - 300);
            String before = source.substring(start, m.start());
            // m.start() 正好指向 new 关键字，所以 before 的末尾是 "name = "。
            // 从末尾往前找最近的 "标识符 ="，那就是被赋值的控件。
            String owner = null;
            Matcher nm = Pattern.compile(
                    "([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*$").matcher(before);
            while (nm.find()) {
                owner = nm.group(1);
            }
            if (owner == null) {
                // 退化：找 before 里最后一个 "name ="
                Matcher nm2 = Pattern.compile(
                        "([A-Za-z_$][A-Za-z0-9_$]*)\\s*=").matcher(before);
                while (nm2.find()) {
                    owner = nm2.group(1);
                }
            }
            if (owner == null) {
                continue;
            }
            WidgetNode n = nodes.get(owner);
            if (n == null) {
                continue;
            }
            for (String raw : body.split(",")) {
                String t = raw.trim();
                if (t.length() >= 2 && t.startsWith("\"") && t.endsWith("\"")) {
                    n.items.add(unescape(t.substring(1, t.length() - 1)));
                }
            }
        }
    }

    // ------------------------------------------------------------ 建树

    /**
     * 用 add(parent, child) 关系建树。
     * <p>
     * 没有任何 add 指向的节点视为顶层容器（通常是 mainPanel）。
     * 若有多个孤立节点，选"子节点最多"的那个当根；
     * 其它孤立节点挂到它下面，避免丢失控件。
     */
    private static WidgetNode buildTree(String source, Map<String, WidgetNode> nodes) {
        Map<String, String> parentOf = new LinkedHashMap<>();
        Matcher m = ADD.matcher(source);
        while (m.find()) {
            String parent = m.group(1);
            String child = m.group(2);
            // 只处理双方都是已知控件的 add，忽略 container.add(...) 之类
            if (nodes.containsKey(parent) && nodes.containsKey(child)
                    && !parent.equals(child)) {
                parentOf.put(child, parent);
            }
        }

        // 找根：没有被别人 add 过的、且是容器的
        List<WidgetNode> roots = new ArrayList<>();
        for (WidgetNode n : nodes.values()) {
            if (!parentOf.containsKey(n.name) && isContainer(n.type)) {
                roots.add(n);
            }
        }
        if (roots.isEmpty()) {
            return null;
        }
        // 挑子节点最多的当根（一般就是 mainPanel）
        WidgetNode root = roots.get(0);
        int best = -1;
        for (WidgetNode r : roots) {
            int c = countChildren(r.name, parentOf);
            if (c > best) {
                best = c;
                root = r;
            }
        }

        // 建树
        for (Map.Entry<String, String> e : parentOf.entrySet()) {
            WidgetNode child = nodes.get(e.getKey());
            WidgetNode parent = nodes.get(e.getValue());
            if (child == null || parent == null || child == root) {
                continue;
            }
            if (!parent.children.contains(child)) {
                parent.children.add(child);
            }
        }
        // 孤立节点（既不是根也没被 add）挂到根下，避免丢失
        for (WidgetNode n : nodes.values()) {
            if (n == root || parentOf.containsKey(n.name)) {
                continue;
            }
            if (!root.children.contains(n)) {
                root.children.add(n);
            }
        }
        // 防止环：把自己从自己的子树里摘掉
        removeCycles(root, new java.util.HashSet<>());
        return root;
    }

    private static int countChildren(String name, Map<String, String> parentOf) {
        int c = 0;
        for (String p : parentOf.values()) {
            if (name.equals(p)) {
                c++;
            }
        }
        return c;
    }

    private static void removeCycles(WidgetNode n, java.util.Set<WidgetNode> seen) {
        if (!seen.add(n)) {
            return;
        }
        n.children.removeIf(c -> c == n || seen.contains(c) && isAncestor(c, n));
        for (WidgetNode c : new ArrayList<>(n.children)) {
            removeCycles(c, seen);
        }
    }

    private static boolean isAncestor(WidgetNode candidate, WidgetNode of) {
        // 简化判断：不做深度搜索，沿 children 找一层足够防住常见环
        return candidate.children.contains(of);
    }

    private static boolean isContainer(String type) {
        try {
            WidgetSpec spec = WidgetSpec.of(type);
            return spec != null && spec.container;
        } catch (Throwable t) {
            return "JPanel".equals(type);
        }
    }

    private static String classifySuper(String source) {
        if (source.contains("extends JDialog")) {
            return "JDialog";
        }
        if (source.contains("extends JFrame")) {
            return "JFrame";
        }
        if (source.contains("extends JPanel")) {
            return "JPanel";
        }
        return "JFrame";
    }

    private static String readPackage(String source) {
        Matcher m = Pattern.compile("^\\s*package\\s+([A-Za-z0-9_.]+)\\s*;",
                Pattern.MULTILINE).matcher(source);
        return m.find() ? m.group(1) : "";
    }

    // ------------------------------------------------------------ 工具

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 反转义 Java 字符串字面量里的常见转义 */
    private static String unescape(String s) {
        if (s == null || s.indexOf('\\') < 0) {
            return s == null ? "" : s;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n':
                        sb.append('\n');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    default:
                        sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}