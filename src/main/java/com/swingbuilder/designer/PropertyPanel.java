package com.swingbuilder.designer;

import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * 属性面板：编辑选中控件的字段名、文本、坐标尺寸、布局管理器。
 * <p>
 * 关于「布局」这一项有个容易误解的点：布局管理器属于**容器自己**，
 * 控制的是它的子控件怎么排。所以：
 * <ul>
 *   <li>选中的是容器 → 显示并允许改它自己的布局</li>
 *   <li>选中的是叶子控件 → 它自己没有布局，改为显示**父容器**的布局，
 *       且只读（因为改动应该去改父容器）。</li>
 * </ul>
 * 早期版本一律显示控件自身的 layout，导致选中按钮时下拉框永远显示
 * null，看起来"属性面板没跟着更新"。
 */
public class PropertyPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public static final String[] LAYOUTS = {
            "null", "BorderLayout", "FlowLayout", "GridLayout",
            "CardLayout", "BoxLayout", "GridBagLayout"
    };

    private final DesignerCanvas canvas;
    private final JPanel body = new JPanel(new GridBagLayout());
    /**
     * 文字样式独立页的容器。
     * <p>
     * 与 body 分开是因为「属性」和「字体」现在是两个标签页，
     * 各自有独立的行号计数与滚动条。
     */
    private final JPanel textBody = new JPanel(new GridBagLayout());
    /** 当前 addRow/addSection 写入的目标容器 */
    private JPanel target = null;
    /** 当前目标容器的行号 */
    private int targetRow = 0;

    private JTextField nameField;
    private JTextField textField;
    private NumericField xField;
    private NumericField yField;
    private NumericField wField;
    private NumericField hField;
    private JComboBox<String> layoutCombo;
    private JLabel layoutHint;

    private boolean updating = false;

    /** 样式选择下拉框：始终可见，不随选中控件变化 */
    private JComboBox<com.swingbuilder.model.UiStyle> styleCombo;
    /** 样式说明文字 */
    private javax.swing.JLabel styleHint;
    /** 顶部固定的界面样式栏 */
    private JComponent styleBar;

    // ---- 文字样式区控件
    private JComboBox<String> fontFamilyCombo;
    private NumericField fontSizeField;
    private JToggleButton boldToggle;
    private JToggleButton italicToggle;
    private JButton colorButton;
    private JComboBox<String> alignCombo;
    private JButton resetTextStyleButton;
    /** 当前文字颜色的预览色块 */
    private JPanel colorSwatch;
    /** 重置按钮常驻引用，便于启用/禁用 */
    private JPanel textStyleRows;

    public PropertyPanel(DesignerCanvas canvas) {
        this.canvas = canvas;
        setLayout(new BorderLayout());
        setBackground(new Color(252, 252, 253));

        body.setBackground(new Color(252, 252, 253));
        body.setBorder(new EmptyBorder(8, 10, 10, 10));
        textBody.setBackground(new Color(252, 252, 253));
        textBody.setBorder(new EmptyBorder(8, 10, 10, 10));

        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        add(sp, BorderLayout.CENTER);

        // 样式选择放在顶部，始终可见（不随选中控件显隐）
        add(buildStyleBar(), BorderLayout.NORTH);

        buildRows();
        syncFromSelection();
    }

    // ---------------------------------------------------- 文字样式

    /**
     * 构建「文字样式」区。
     * <p>
     * 交互设计：
     * <ul>
     *   <li>字体下拉选「(默认)」时不写字体名，交给 L&amp;F</li>
     *   <li>字号 0 表示默认；有数值才生效</li>
     *   <li>粗体/斜体是开关按钮，可同时开启</li>
     *   <li>颜色按钮点开取色器；旁边色块是当前色预览</li>
     *   <li>对齐三选一，选「默认」时不生成对齐代码</li>
     *   <li>底部「重置」一键恢复全部默认</li>
     * </ul>
     */
    private void buildTextStylePage() {
        // 切到「字体」页的容器，行号独立计数
        target = textBody;
        targetRow = 0;

        addSection("文字样式");

        // ---- 字体
        fontFamilyCombo = new JComboBox<>(fontFamilyChoices());
        fontFamilyCombo.setFont(fontFamilyCombo.getFont()
                .deriveFont(Font.PLAIN, 11f));
        fontFamilyCombo.addActionListener(e -> {
            if (!updating) {
                applyTextStyle(ts -> ts.fontFamily = selectedFamily());
            }
        });
        addRow("字体", fontFamilyCombo);

        // ---- 字号
        fontSizeField = new NumericField(0, 0, 200);
        // 必须开可编辑：NumericField 默认 editable=false，
        // 不开的话拖动、滚轮、双击输入全部被拦掉，字号怎么调都没反应
        fontSizeField.setValueEditable(true);
        fontSizeField.setToolTipText("0 表示跟随默认；常用 12~18，"
                + "可拖动、滚轮或双击输入");
        fontSizeField.addChangeListener(e -> {
            if (!updating) {
                int v = (int) Math.round(fontSizeField.getDoubleValue());
                applyTextStyle(ts -> ts.fontSize = v);
            }
        });
        addRow("字号", fontSizeField);

        // ---- 粗体 / 斜体（并排两个开关）
        JPanel styleRow = new JPanel(new GridLayout(1, 2, 6, 0));
        styleRow.setOpaque(false);
        boldToggle = makeStyleToggle("B", "加粗",
                getFont().deriveFont(Font.BOLD, 12f));
        italicToggle = makeStyleToggle("I", "斜体",
                getFont().deriveFont(Font.ITALIC, 12f));
        boldToggle.addActionListener(e -> {
            if (!updating) {
                boolean on = boldToggle.isSelected();
                applyTextStyle(ts -> ts.bold = on);
            }
        });
        italicToggle.addActionListener(e -> {
            if (!updating) {
                boolean on = italicToggle.isSelected();
                applyTextStyle(ts -> ts.italic = on);
            }
        });
        styleRow.add(boldToggle);
        styleRow.add(italicToggle);
        addRow("字形", styleRow);

        // ---- 颜色
        JPanel colorRow = new JPanel(new BorderLayout(6, 0));
        colorRow.setOpaque(false);
        colorSwatch = new JPanel();
        colorSwatch.setPreferredSize(new Dimension(22, 22));
        colorSwatch.setBorder(BorderFactory.createLineBorder(
                new Color(190, 196, 205)));
        colorRow.add(colorSwatch, BorderLayout.WEST);

        colorButton = new JButton("选择颜色…");
        colorButton.setFont(colorButton.getFont().deriveFont(Font.PLAIN, 11f));
        colorButton.addActionListener(e -> pickTextColor());
        colorRow.add(colorButton, BorderLayout.CENTER);
        addRow("颜色", colorRow);

        // ---- 对齐
        alignCombo = new JComboBox<>(new String[]{
                "(默认)", "左对齐", "居中", "右对齐"});
        alignCombo.setFont(alignCombo.getFont().deriveFont(Font.PLAIN, 11f));
        alignCombo.addActionListener(e -> {
            if (!updating) {
                String a;
                switch (alignCombo.getSelectedIndex()) {
                    case 1:
                        a = "left";
                        break;
                    case 2:
                        a = "center";
                        break;
                    case 3:
                        a = "right";
                        break;
                    default:
                        a = "";
                }
                applyTextStyle(ts -> ts.align = a);
            }
        });
        addRow("对齐", alignCombo);

        // ---- 重置
        resetTextStyleButton = new JButton("重置为默认");
        resetTextStyleButton.setFont(resetTextStyleButton.getFont()
                .deriveFont(Font.PLAIN, 11f));
        resetTextStyleButton.setToolTipText("把字体、字号、字形、颜色、对齐全部恢复默认");
        resetTextStyleButton.addActionListener(e -> {
            WidgetNode n = canvas.getSelected();
            if (n == null) {
                return;
            }
            n.textStyle.reset();
            syncTextStyle();
            canvas.notifyModelChanged();
            canvas.repaint();
        });
        JPanel resetRow = new JPanel(new BorderLayout());
        resetRow.setOpaque(false);
        resetRow.add(resetTextStyleButton, BorderLayout.EAST);
        addRow("", resetRow);

        // 字体页同样需要底部填充
        addFiller();

        // 复位，后续再往属性页加内容时不会跑错地方
        target = null;
        targetRow = 0;
    }

    /** 造一个字形开关按钮（B / I） */
    private JToggleButton makeStyleToggle(String label, String tip,
                                          Font f) {
        JToggleButton t = new JToggleButton(label);
        t.setFont(f);
        t.setToolTipText(tip);
        t.setFocusable(false);
        t.setMargin(new Insets(2, 6, 2, 6));
        return t;
    }

    /** 常用字体列表，首项是「默认」 */
    private String[] fontFamilyChoices() {
        // 只列跨平台常见的几种，避免列出系统里不存在的字体
        return new String[]{
                "(默认)", "SansSerif", "Serif", "Monospaced",
                "Dialog", "DialogInput",
                "Microsoft YaHei", "SimSun", "SimHei",
                "Arial", "Times New Roman", "Courier New"};
    }

    /** 从下拉框取出要写入的字体名，选「(默认)」返回空串 */
    private String selectedFamily() {
        Object v = fontFamilyCombo.getSelectedItem();
        if (v == null) {
            return "";
        }
        String s = v.toString();
        return s.startsWith("(") ? "" : s;
    }

    /** 统一的样式修改入口：改完后同步控件、重绘、写回源码 */
    private void applyTextStyle(java.util.function.Consumer<
            com.swingbuilder.model.TextStyle> mutator) {
        WidgetNode n = canvas.getSelected();
        if (n == null) {
            return;
        }
        mutator.accept(n.textStyle);
        canvas.notifyModelChanged();
        canvas.repaint();
        // 改完刷新一次色块，让预览与实际一致
        updateColorSwatch(n.textStyle);
    }

    /** 打开取色器 */
    private void pickTextColor() {
        WidgetNode n = canvas.getSelected();
        if (n == null) {
            return;
        }
        java.awt.Color init = n.textStyle.hasColor()
                ? new java.awt.Color(n.textStyle.colorRgb)
                : java.awt.Color.BLACK;
        java.awt.Color c = JColorChooser.showDialog(this, "选择文字颜色", init);
        if (c != null) {
            n.textStyle.colorRgb = c.getRGB() & 0xFFFFFF;
            updateColorSwatch(n.textStyle);
            canvas.notifyModelChanged();
            canvas.repaint();
        }
    }

    private void updateColorSwatch(com.swingbuilder.model.TextStyle ts) {
        if (colorSwatch == null) {
            return;
        }
        if (ts.hasColor()) {
            colorSwatch.setBackground(new java.awt.Color(ts.colorRgb));
        } else {
            // 未设置时显示斜纹空白，区别于"选了白色"
            colorSwatch.setBackground(new Color(246, 247, 249));
        }
        colorSwatch.repaint();
    }

    /** 把选中控件的文字样式同步到界面控件 */
    private void syncTextStyle() {
        WidgetNode n = canvas.getSelected();
        if (fontFamilyCombo == null) {
            return;
        }
        com.swingbuilder.model.TextStyle ts = n == null
                ? new com.swingbuilder.model.TextStyle() : n.textStyle;

        updating = true;
        try {
            // 字体
            String fam = ts.fontFamily == null ? "" : ts.fontFamily;
            if (fam.isEmpty()) {
                fontFamilyCombo.setSelectedIndex(0);
            } else {
                boolean found = false;
                for (int i = 1; i < fontFamilyCombo.getItemCount(); i++) {
                    if (fam.equals(fontFamilyCombo.getItemAt(i))) {
                        fontFamilyCombo.setSelectedIndex(i);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    // 不在预设列表里（比如从旧文件读出来的），原样显示
                    fontFamilyCombo.addItem(fam);
                    fontFamilyCombo.setSelectedItem(fam);
                }
            }

            fontSizeField.setDoubleValue(ts.fontSize);
            boldToggle.setSelected(ts.bold);
            italicToggle.setSelected(ts.italic);

            switch (ts.align == null ? "" : ts.align) {
                case "left":
                    alignCombo.setSelectedIndex(1);
                    break;
                case "center":
                    alignCombo.setSelectedIndex(2);
                    break;
                case "right":
                    alignCombo.setSelectedIndex(3);
                    break;
                default:
                    alignCombo.setSelectedIndex(0);
            }
            updateColorSwatch(ts);
        } finally {
            updating = false;
        }
        updateTextStyleEnabled(n);
    }

    /** 没选中控件时禁用整块；某些控件不支持对齐时禁掉对齐下拉 */
    private void updateTextStyleEnabled(WidgetNode n) {
        boolean on = n != null;
        for (JComponent c : new JComponent[]{
                fontFamilyCombo, fontSizeField, boldToggle, italicToggle,
                colorButton, alignCombo, resetTextStyleButton}) {
            if (c != null) {
                c.setEnabled(on);
            }
        }
        // NumericField 的"可编辑"与"启用"是两套标志：
        // setEnabled(false) 会连带关掉交互，重新启用时要一并恢复 editable，
        // 否则选中控件后字号框看着是亮的，却依然拖不动
        if (fontSizeField != null) {
            fontSizeField.setValueEditable(on);
        }
        if (on && alignCombo != null) {
            alignCombo.setEnabled(supportsAlign(n.type));
        }
    }

    /** 与 CodeGenerator 保持一致的"支持对齐"判断 */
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

    /**
     * 顶部样式选择栏。
     * <p>
     * 为什么放在属性面板顶部而不是单开对话框：样式是"随时想换来看看"的
     * 属性，放在常驻位置点一下就能切，比每次开对话框顺手。
     */
    private JComponent buildStyleBar() {
        JPanel bar = new JPanel(new BorderLayout(0, 2));
        bar.setBackground(new Color(246, 248, 251));
        bar.setBorder(new EmptyBorder(8, 10, 8, 10));

        JPanel topRow = new JPanel(new BorderLayout(6, 0));
        topRow.setOpaque(false);
        JLabel lbl = new JLabel("界面样式");
        lbl.setFont(lbl.getFont().deriveFont(Font.BOLD, 11f));
        topRow.add(lbl, BorderLayout.WEST);

        styleCombo = new JComboBox<>(
                com.swingbuilder.model.UiStyle.all().toArray(
                        new com.swingbuilder.model.UiStyle[0]));
        styleCombo.setFont(styleCombo.getFont().deriveFont(Font.PLAIN, 11f));
        // 用自定义渲染器：显示名 + 小色块，让风格差异一眼可见
        styleCombo.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(
                    JList<?> list, Object value, int index,
                    boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index,
                        isSelected, cellHasFocus);
                if (value instanceof com.swingbuilder.model.UiStyle) {
                    com.swingbuilder.model.UiStyle st =
                            (com.swingbuilder.model.UiStyle) value;
                    setText(st.displayName);
                    setIcon(new ColorSwatch(st));
                    setBorder(new EmptyBorder(2, 2, 2, 2));
                    setFont(getFont().deriveFont(Font.PLAIN, 11f));
                }
                return this;
            }
        });
        styleCombo.addActionListener(e -> {
            if (!updating) {
                applyStyleSelection();
            }
        });
        topRow.add(styleCombo, BorderLayout.CENTER);
        bar.add(topRow, BorderLayout.NORTH);

        styleHint = new JLabel(" ");
        styleHint.setFont(styleHint.getFont().deriveFont(Font.PLAIN, 10f));
        styleHint.setForeground(new Color(120, 128, 140));
        bar.add(styleHint, BorderLayout.SOUTH);
        styleBar = bar;
        return bar;
    }

    /** 样式下拉框左侧的小色块图标，直观体现主色与底色 */
    private static final class ColorSwatch implements javax.swing.Icon {
        private final com.swingbuilder.model.UiStyle st;

        ColorSwatch(com.swingbuilder.model.UiStyle st) {
            this.st = st;
        }

        @Override
        public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                        java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                // 底色圆角矩形
                g2.setColor(new Color(st.backgroundRgb));
                g2.fillRoundRect(x, y, 14, 14, 5, 5);
                // 主色小方
                g2.setColor(new Color(st.accentRgb));
                g2.fillRoundRect(x + 3, y + 3, 8, 8, 3, 3);
                // 描边
                g2.setColor(new Color(0, 0, 0, 40));
                g2.drawRoundRect(x, y, 13, 13, 5, 5);
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    /** 用户切换样式：写进模型、刷新画布、触发代码重生成 */
    private void applyStyleSelection() {
        Object sel = styleCombo.getSelectedItem();
        if (!(sel instanceof com.swingbuilder.model.UiStyle)) {
            return;
        }
        com.swingbuilder.model.UiStyle st = (com.swingbuilder.model.UiStyle) sel;
        com.swingbuilder.model.FormModel m = canvas.getModel();
        if (m == null || st.id.equals(m.styleId)) {
            return;
        }
        m.styleId = st.id;
        m.dirty = true;
        updateStyleHint(st);
        // 画布按新样式重绘（背景/网格明暗）
        canvas.repaint();
        // 通知外部把改动写回源码
        canvas.notifyModelChanged();
    }

    private void updateStyleHint(com.swingbuilder.model.UiStyle st) {
        if (styleHint == null) {
            return;
        }
        String d = st.description == null ? "" : st.description;
        if (!st.isAvailable()) {
            d = d + "（当前环境不支持该外观，将回退）";
        }
        styleHint.setText("<html><body style='width:200px'>" + d + "</body></html>");
    }

    /** 外部（打开文件/新建）切换模型后，把下拉框同步到模型里的样式 */
    public void syncStyle() {
        if (styleCombo == null) {
            return;
        }
        com.swingbuilder.model.FormModel m = canvas.getModel();
        com.swingbuilder.model.UiStyle cur = m == null
                ? com.swingbuilder.model.UiStyle.defaultStyle() : m.style();
        updating = true;
        try {
            styleCombo.setSelectedItem(cur);
            updateStyleHint(cur);
        } finally {
            updating = false;
        }
    }

    private void buildRows() {
        nameField = new JTextField();
        nameField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyName();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyName();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyName();
            }
        });

        textField = new JTextField();
        textField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyText();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyText();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyText();
            }
        });

        // 用可拖动数值框替代 JSpinner：鼠标按住左右拖即可增减
        xField = geometryField(0, 4000);
        yField = geometryField(0, 4000);
        wField = geometryField(1, 4000);
        hField = geometryField(1, 4000);

        layoutCombo = new JComboBox<>(LAYOUTS);
        layoutCombo.addActionListener(e -> applyLayout());

        layoutHint = new JLabel(" ");
        layoutHint.setFont(layoutHint.getFont().deriveFont(Font.PLAIN, 10.5f));
        layoutHint.setForeground(new Color(140, 148, 160));

        addSection("标识");
        addRow("字段名", nameField);
        addRow("显示文本", textField);

        addSection("位置与尺寸");
        addRow("X", xField);
        addRow("Y", yField);
        addRow("宽 W", wField);
        addRow("高 H", hField);

        addSection("布局");
        addRow("布局管理器", layoutCombo);
        addHint(layoutHint);

        // 使用提示必须放在切页之前。
        // buildTextStylePage() 会把 targetRow 重置为 0 并切到字体页，
        // 之后再往属性页加内容就会落到第 0 行——表现为提示跑最上面、
        // 填充面板紧随其后，把下面的字段全都推到中间。
        JLabel tip = new JLabel("<html><body style='width:180px'>"
                + "数值框：按住左右拖动可增减，<br>"
                + "Shift 加速 10 倍，Alt 微调，<br>"
                + "双击可输入，滚轮可微调"
                + "</body></html>");
        tip.setFont(tip.getFont().deriveFont(Font.PLAIN, 10.5f));
        tip.setForeground(new Color(150, 158, 170));
        addHint(tip);

        // 底部填充：把剩余竖直空间吃掉，内容才不会被拉伸
        addFiller();

        // 属性页到此完整，再切去构建字体页
        buildTextStylePage();
    }

    /**
     * 在当前目标容器的末尾放一个可拉伸的透明面板。
     * <p>
     * 没有它的话，GridBagLayout 会把最后一行拉满整个高度，
     * 表现为控件之间出现奇怪的间距。
     */
    private void addFiller() {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        // 用 targetRow 而不是别的计数器，否则会放到错误的行上
        gc.gridy = targetRow++;
        gc.gridwidth = 2;
        gc.weighty = 1;
        gc.fill = GridBagConstraints.BOTH;
        tgt().add(new JPanel() {
            private static final long serialVersionUID = 1L;

            {
                setOpaque(false);
            }
        }, gc);
    }

    /** 构造一个坐标/尺寸用的可拖动数值框 */
    private NumericField geometryField(int min, int max) {
        NumericField f = new NumericField(min, min, max);
        f.addChangeListener(e -> applyGeometry());
        // 失焦时把输入框内容提交掉
        f.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (f.isEditable()) {
                    f.commitEdit();
                }
            }
        });
        return f;
    }

    /** 目标容器：默认为「属性」页 */
    private JPanel tgt() {
        return target == null ? body : target;
    }

    private void addSection(String title) {
        JPanel t = tgt();
        JLabel l = new JLabel(title);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 11.5f));
        l.setForeground(new Color(110, 118, 130));
        l.setBorder(new EmptyBorder(targetRow == 0 ? 0 : 14, 0, 6, 0));

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = targetRow++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        t.add(l, gc);
    }

    private void addRow(String label, JComponent comp) {
        JPanel t = tgt();
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = targetRow;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(2, 0, 2, 8);
        JLabel l = new JLabel(label);
        l.setFont(l.getFont().deriveFont(Font.PLAIN, 12f));
        l.setForeground(new Color(70, 78, 90));
        l.setPreferredSize(new Dimension(72, 24));
        t.add(l, gc);

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = targetRow++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(2, 0, 2, 0);
        t.add(comp, gc);
    }

    private void addHint(JComponent comp) {
        JPanel t = tgt();
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = targetRow++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(2, 0, 2, 0);
        t.add(comp, gc);
    }

    // ------------------------------------------------------------- 同步

    /**
     * 「属性」页：标识 / 位置尺寸 / 布局。
     * <p>
     * 顶部固定栏（界面样式下拉）不在这里，由外部统一放。
     */
    public JComponent propertiesPage() {
        return body;
    }

    /** 「字体」页：控件文字样式 */
    public JComponent textStylePage() {
        return textBody;
    }

    /** 顶部固定栏（界面样式），由外部决定放在哪一层 */
    public JComponent styleBarComponent() {
        return styleBar;
    }

    /** 选中项变化时刷新全部字段 */
    public void syncFromSelection() {
        WidgetNode n = canvas.getSelected();
        updating = true;
        try {
            boolean enabled = n != null;
            setAllEnabled(enabled);
            if (!enabled) {
                nameField.setText("");
                textField.setText("");
                xField.setDoubleValue(0);
                yField.setDoubleValue(0);
                wField.setDoubleValue(1);
                hField.setDoubleValue(1);
                layoutCombo.setSelectedItem("null");
                layoutCombo.setEnabled(false);
                layoutHint.setText(" ");
                // 没选中控件时文字样式区也要复位并禁用，否则会残留上一个控件的值
                syncTextStyle();
                return;
            }
            nameField.setText(n.name);
            textField.setText(n.text == null ? "" : n.text);
            xField.setDoubleValue(n.x);
            yField.setDoubleValue(n.y);
            wField.setDoubleValue(n.w);
            hField.setDoubleValue(n.h);
            textField.setEnabled(isTextCapable(n));

            syncLayoutSection(n);
        } finally {
            updating = false;
        }
        // 放在 finally 之后：syncTextStyle 自己会管 updating 标志，
        // 嵌在 finally 里会被外层提前复位
        syncTextStyle();
    }

    /**
     * 布局区域同步。
     * <p>
     * 两条独立规则，别混在一起：
     * <ol>
     *   <li><b>布局下拉框</b>：容器显示自己的布局（可改）；
     *       叶子控件显示父容器的布局（只读，因为该去改父容器）。</li>
     *   <li><b>X/Y/W/H 能否手改</b>：只看**父容器**是不是 null 布局。
     *       和当前控件自己是什么布局无关 —— 容器自己也可能被更上层
     *       的布局管着。</li>
     * </ol>
     */
    private void syncLayoutSection(WidgetNode n) {
        boolean isContainer = WidgetSpec.of(n.type).container;
        WidgetNode parent = canvas.getModel() == null
                ? null : canvas.getModel().parentOf(n);

        if (isContainer) {
            layoutCombo.setSelectedItem(n.layout == null ? "null" : n.layout);
            layoutCombo.setEnabled(true);
            boolean free = "null".equals(n.layout == null ? "null" : n.layout);
            layoutHint.setText(free ? "子控件可自由拖动" : "子控件位置由该布局决定");
        } else if (parent == null) {
            layoutCombo.setSelectedItem("null");
            layoutCombo.setEnabled(false);
            layoutHint.setText(" ");
        } else {
            String pl = parent.layout == null ? "null" : parent.layout;
            layoutCombo.setSelectedItem(pl);
            layoutCombo.setEnabled(false);
            layoutHint.setText("属于父容器「" + parent.name + "」");
        }

        // 几何可编辑性取决于父容器的布局。
        //
        // 布局管理器下 X/Y 由布局算出来，手填会被下一次布局覆盖，
        // 所以仍然禁用；但要给出明确说明，否则用户以为插件坏了。
        // 画布上这些控件是可以拖的——拖动会翻译成布局约束的变化。
        if (parent == null) {
            setGeometryEditable(true);
        } else {
            String pl = parent.layout == null ? "null" : parent.layout;
            boolean free = "null".equals(pl);
            setGeometryEditable(free);
            if (!free) {
                xField.setToolTipText("位置由「" + pl
                        + "」决定；请在画布上拖动控件，会自动换算成布局位置");
                yField.setToolTipText("位置由「" + pl
                        + "」决定；请在画布上拖动控件，会自动换算成布局位置");
                wField.setToolTipText("尺寸由「" + pl + "」决定");
                hField.setToolTipText("尺寸由「" + pl + "」决定");
            } else {
                xField.setToolTipText(null);
                yField.setToolTipText(null);
                wField.setToolTipText(null);
                hField.setToolTipText(null);
            }
        }
    }

    private void setGeometryEditable(boolean b) {
        xField.setValueEditable(b);
        yField.setValueEditable(b);
        wField.setValueEditable(b);
        hField.setValueEditable(b);
    }

    private boolean isTextCapable(WidgetNode n) {
        switch (n.type) {
            case "JPanel":
            case "JScrollPane":
            case "JTabbedPane":
            case "JSplitPane":
            case "JToolBar":
            case "JDesktopPane":
            case "JViewport":
            case "JPopupMenu":
            case "JMenuBar":
            case "Box":
            case "JTable":
            case "JTree":
            case "JList":
            case "JComboBox":
            case "JSpinner":
            case "JProgressBar":
            case "JSlider":
            case "JSeparator":
            case "JScrollBar":
            case "JFileChooser":
            case "JColorChooser":
                return false;
            default:
                return true;
        }
    }

    private void setAllEnabled(boolean b) {
        nameField.setEnabled(b);
        textField.setEnabled(b);
        layoutCombo.setEnabled(b);
        if (!b) {
            setGeometryEditable(false);
        }
    }

    // ------------------------------------------------------------- 应用

    private void applyName() {
        if (updating) {
            return;
        }
        WidgetNode n = canvas.getSelected();
        if (n == null || canvas.getModel() == null) {
            return;
        }
        String v = nameField.getText().trim();
        if (v.isEmpty() || !v.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            return;
        }
        WidgetNode other = canvas.getModel().findByName(v);
        if (other != null && other != n) {
            return;
        }
        n.name = v;
        canvas.repaint();
        notifyChange();
    }

    private void applyText() {
        if (updating) {
            return;
        }
        WidgetNode n = canvas.getSelected();
        if (n == null) {
            return;
        }
        n.text = textField.getText();
        canvas.repaint();
        notifyChange();
    }

    private void applyGeometry() {
        if (updating) {
            return;
        }
        WidgetNode n = canvas.getSelected();
        if (n == null) {
            return;
        }
        n.x = (int) Math.round(xField.getDoubleValue());
        n.y = (int) Math.round(yField.getDoubleValue());
        n.w = (int) Math.max(1, Math.round(wField.getDoubleValue()));
        n.h = (int) Math.max(1, Math.round(hField.getDoubleValue()));

        // 选中根容器时，它的宽高就是整个窗体的宽高。
        // 生成代码里的 setSize(model.width, model.height) 取的是 FormModel
        // 的字段，不跟 root 同步的话，改尺寸代码不会变。
        syncFormSizeFromRoot(n);

        canvas.invalidateLayoutCache();
        canvas.repaint();
        notifyChange();
    }

    /** 根容器的尺寸变化要回写到窗体级尺寸 */
    private void syncFormSizeFromRoot(WidgetNode n) {
        if (canvas.getModel() == null || n != canvas.getModel().root) {
            return;
        }
        canvas.getModel().width = n.w;
        canvas.getModel().height = n.h;
    }

    private void applyLayout() {
        if (updating) {
            return;
        }
        WidgetNode n = canvas.getSelected();
        if (n == null) {
            return;
        }
        // 只有容器能改布局
        if (!WidgetSpec.of(n.type).container) {
            return;
        }
        String v = (String) layoutCombo.getSelectedItem();
        n.layout = v == null ? "null" : v;
        canvas.invalidateLayoutCache();
        canvas.repaint();
        notifyChange();
        // 布局一改，控件的可编辑性也随之变化，立即刷新面板
        syncFromSelection();
    }

    /**
     * 声明模型已改。
     * <p>
     * 必须走 canvas.notifyModelChanged()，它会触发 onChange 回调，
     * 进而启动防抖生成、把改动写回源码。只设置 dirty 标志是不够的
     * ——那会导致"面板上改了值，代码里纹丝不动"。
     */
    private void notifyChange() {
        canvas.notifyModelChanged();
    }
}