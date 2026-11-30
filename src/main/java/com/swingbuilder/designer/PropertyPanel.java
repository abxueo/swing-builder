package com.swingbuilder.designer;

import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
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

    public PropertyPanel(DesignerCanvas canvas) {
        this.canvas = canvas;
        setLayout(new BorderLayout());
        setBackground(new Color(252, 252, 253));

        body.setBackground(new Color(252, 252, 253));
        body.setBorder(new EmptyBorder(8, 10, 10, 10));

        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        add(sp, BorderLayout.CENTER);

        // 样式选择放在顶部，始终可见（不随选中控件显隐）
        add(buildStyleBar(), BorderLayout.NORTH);

        buildRows();
        syncFromSelection();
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

    private int row = 0;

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

        // 使用提示
        JLabel tip = new JLabel("<html><body style='width:180px'>"
                + "数值框：按住左右拖动可增减，<br>"
                + "Shift 加速 10 倍，Alt 微调，<br>"
                + "双击可输入，滚轮可微调"
                + "</body></html>");
        tip.setFont(tip.getFont().deriveFont(Font.PLAIN, 10.5f));
        tip.setForeground(new Color(150, 158, 170));
        addHint(tip);

        // 底部填充
        GridBagConstraints gc = new GridBagConstraints();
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

    private void addSection(String title) {
        JLabel l = new JLabel(title);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 11.5f));
        l.setForeground(new Color(110, 118, 130));
        l.setBorder(new EmptyBorder(row == 0 ? 0 : 14, 0, 6, 0));

        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        body.add(l, gc);
    }

    private void addRow(String label, JComponent comp) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row;
        gc.anchor = GridBagConstraints.WEST;
        gc.insets = new Insets(2, 0, 2, 8);
        JLabel l = new JLabel(label);
        l.setFont(l.getFont().deriveFont(Font.PLAIN, 12f));
        l.setForeground(new Color(70, 78, 90));
        l.setPreferredSize(new Dimension(72, 24));
        body.add(l, gc);

        gc = new GridBagConstraints();
        gc.gridx = 1;
        gc.gridy = row++;
        gc.weightx = 1;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(2, 0, 2, 0);
        body.add(comp, gc);
    }

    private void addHint(JComponent comp) {
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0;
        gc.gridy = row++;
        gc.gridwidth = 2;
        gc.anchor = GridBagConstraints.WEST;
        gc.fill = GridBagConstraints.HORIZONTAL;
        gc.insets = new Insets(2, 0, 2, 0);
        body.add(comp, gc);
    }

    // ------------------------------------------------------------- 同步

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

        // 几何可编辑性只取决于父容器的布局
        if (parent == null) {
            setGeometryEditable(true);
        } else {
            String pl = parent.layout == null ? "null" : parent.layout;
            setGeometryEditable("null".equals(pl));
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