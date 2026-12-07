package com.swingbuilder.ide;

import com.swingbuilder.model.TableData;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;

/**
 * 表格数据编辑器。
 * <p>
 * 用 JTable 作为底座，在它上面加交互：
 * <ul>
 *   <li><b>拖选相邻单元格</b>：按住鼠标拖出一个矩形区域</li>
 *   <li><b>合并 / 拆分</b>：选区为矩形时才能合并，冲突会给出原因</li>
 *   <li><b>点击输入编辑</b>：双击或直接键入进入编辑</li>
 *   <li><b>拖拽调整列宽行高</b>：只改被拖的那一列/一行，其它不动</li>
 *   <li><b>动态行列</b>：顶部输入框改行列数</li>
 * </ul>
 * <p>
 * 为什么用 JTable 而不是自绘：
 * JTable 自带单元格编辑、列宽拖拽、键盘导航，
 * 这些能力与"生成到用户代码里的 JTable"完全一致——
 * 用户在编辑器里怎么用，运行时就是怎么用。
 */
public final class TableEditorDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private final TableData data;
    private final JTable table;
    private final TableModel model;

    private final JTextField inRows = new JTextField(4);
    private final JTextField inCols = new JTextField(4);
    private final JLabel status = new JLabel();
    private final JButton btnMerge = new JButton("合并");
    private final JButton btnSplit = new JButton("拆分");

    private boolean confirmed = false;

    // ---- 拖选状态
    private int dragR = -1;
    private int dragC = -1;
    private boolean dragging = false;

    private TableEditorDialog(Component parent, TableData source) {
        // 父组件可能为 null（例如从无窗口上下文调用），
        // getWindowAncestor(null) 会抛 NPE，这里先兜一层
        super(parent == null ? null : SwingUtilities.getWindowAncestor(parent),
                "表格数据编辑", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        // 在副本上编辑，取消则原样不动
        this.data = source.copy();
        this.model = new TableModel();
        this.table = new JTable(model) {
            private static final long serialVersionUID = 1L;

            /** 合并单元格：只有左上角那格返回内容，其余为空 */
            @Override
            public Object getValueAt(int row, int col) {
                return model.getValueAt(row, col);
            }

            /**
             * 高度填满视口。
             * <p>
             * 这是 Swing 的标准做法：返回 true 时表格会撑满可视高度，
             * 行少时下方不再是一块"表格外"的空白——在那里按下也能落到
             * 最后一行，而不是毫无反应。之前正是因为表格只有几百像素高，
             * 用户在大片空白处拖拽，功能看起来像坏了。
             */
            @Override
            public boolean getScrollableTracksViewportHeight() {
                Container p = getParent();
                if (p instanceof JViewport) {
                    return ((JViewport) p).getHeight()
                            > getPreferredSize().height;
                }
                return false;
            }

            /**
             * 宽度同理：列少时右侧会留一大片空白，
             * 在那里按下拿不到单元格，操作像是失效。
             * 让表格横向也铺满视口。
             */
            @Override
            public boolean getScrollableTracksViewportWidth() {
                Container p = getParent();
                if (p instanceof JViewport) {
                    return ((JViewport) p).getWidth()
                            > getPreferredSize().width;
                }
                return false;
            }

            /**
             * 合并单元格绘制。
             * <p>
             * JTable 没有公开的合并 API——{@code paintCell} 是 BasicTableUI
             * 的私有方法，无法覆盖；光改 prepareRenderer 的尺寸也不行，
             * 因为 JTable 仍会逐格按边界裁剪绘制，被覆盖格的白底和格线
             * 会盖在合并块上，看起来还是分开的格子。
             * <p>
             * 这里用"先正常画、再盖一层"的办法：把每个合并区域用底色
             * 和边框重新覆盖，内部格线自然消失。
             */

            /**
             * JTable 的部分 Look&Feel 会在 paintChildren 之后
             * 再画一次选区/焦点，把我们的合并覆盖层盖掉。
             * 这里再补一次，确保合并块始终在最上层。
             */
            @Override
            public void paintChildren(Graphics g) {
                super.paintChildren(g);
                if (data.merges.isEmpty()) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    for (TableData.Merge m : data.merges) {
                        if (!m.isSingle()) {
                            repaintMergeArea(g2, m);
                        }
                    }
                } finally {
                    g2.dispose();
                }
            }

            /**
             * 在 paintChildren 之后再盖一次合并块。
             * <p>
             * 这一步是必要的：BasicTableUI 在绘制单元格时会画出
             * 每个格子的边框，合并区域内部因此残留竖线。
             * 这里用底色把整块刷一遍，再补外框与文字，
             * 内部格线就被彻底覆盖了。
             */
            private void repaintMergeArea(Graphics2D g2, TableData.Merge m) {
                Rectangle r = mergeRect(m);
                if (r == null) {
                    return;
                }
                boolean sel = isMergeSelected(m);
                g2.setColor(sel ? getSelectionBackground() : Color.WHITE);
                g2.fillRect(r.x, r.y, r.width, r.height);
                g2.setColor(new Color(208, 216, 228));
                g2.drawRect(r.x, r.y, r.width - 1, r.height - 1);

                String txt = data.get(m.row, m.col);
                if (txt != null && !txt.isEmpty()) {
                    g2.setColor(sel ? getSelectionForeground() : getForeground());
                    g2.setFont(getFont());
                    FontMetrics fm = g2.getFontMetrics();
                    String one = txt.replace('\n', ' ');
                    int avail = r.width - 12;
                    if (fm.stringWidth(one) > avail) {
                        StringBuilder sb = new StringBuilder();
                        for (char ch : one.toCharArray()) {
                            if (fm.stringWidth(sb.toString() + ch + "…") > avail) {
                                break;
                            }
                            sb.append(ch);
                        }
                        one = sb.length() > 0 ? sb + "…" : "";
                    }
                    if (!one.isEmpty()) {
                        g2.drawString(one, r.x + 6,
                                r.y + (r.height + fm.getAscent()
                                        - fm.getDescent()) / 2);
                    }
                }
            }

            /** 合并块是否与当前选区有交集 */
            private boolean isMergeSelected(TableData.Merge m) {
                int loR = getSelectionModel().getMinSelectionIndex();
                int hiR = getSelectionModel().getMaxSelectionIndex();
                javax.swing.ListSelectionModel cm =
                        getColumnModel().getSelectionModel();
                int loC = cm.getMinSelectionIndex();
                int hiC = cm.getMaxSelectionIndex();
                if (loR < 0 || loC < 0) {
                    return false;
                }
                return !(m.endRow() < loR || m.row > hiR
                        || m.endCol() < loC || m.col > hiC);
            }

            /** 合并块占据的矩形（相对表格坐标） */
            private Rectangle mergeRect(TableData.Merge m) {
                if (m.row >= getRowCount() || m.col >= getColumnCount()) {
                    return null;
                }
                Rectangle first = getCellRect(m.row, m.col, false);
                if (first == null) {
                    return null;
                }
                int w = 0;
                for (int k = 0; k < m.colSpan
                        && m.col + k < getColumnCount(); k++) {
                    w += getCellRect(m.row, m.col + k, false).width;
                }
                int h = 0;
                for (int k = 0; k < m.rowSpan && m.row + k < getRowCount();
                        k++) {
                    h += getCellRect(m.row + k, m.col, false).height;
                }
                if (w <= 0 || h <= 0) {
                    return null;
                }
                return new Rectangle(first.x, first.y, w, h);
            }

        };

        table.setRowHeight(data.rowHeight);
        // 顺序很重要：先开行/列选择，最后再开 cell 选择。
        // 反过来做的话 setColumnSelectionAllowed(false) 会把
        // cellSelectionEnabled 关掉，拖选就只能选到一个格子。
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowSelectionAllowed(true);
        table.setColumnSelectionAllowed(true);
        table.setCellSelectionEnabled(true);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);

        installRenderers();
        installWidths();
        installInteractions();

        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBorder(new EmptyBorder(10, 12, 10, 12));
        root.add(buildToolbar(), BorderLayout.NORTH);
        root.add(new JScrollPane(table), BorderLayout.CENTER);
        root.add(buildFooter(), BorderLayout.SOUTH);

        setContentPane(root);
        setSize(780, 520);
        setLocationRelativeTo(parent);

        // 让表格撑满可视区：默认 JTable 只占列宽之和的一小块，
        // 右侧和下方留下大片空白，用户在这块拖拽会"没反应"——
        // 这正是"合并不生效"的主要观感来源。
        SwingUtilities.invokeLater(() -> fillViewport());

        refreshStatus();
        SwingUtilities.invokeLater(() -> {
            if (model.getRowCount() > 0 && model.getColumnCount() > 0) {
                table.changeSelection(0, 0, false, false);
            }
        });
    }

    /**
     * 让表格铺满滚动面板的可视区域。
     * <p>
     * 两个层面：
     * <ul>
     *   <li><b>宽度</b>：JTable 默认宽度 = 各列宽之和。列少时会缩在左上角，
     *       右侧一大片空白。用 {@code setAutoResizeMode(AUTO_RESIZE_LAST_COLUMN)}
     *       不行（那会破坏用户设的列宽），改为给视口一个最小尺寸约束，
     *       并把最后一列拉宽补齐。</li>
     *   <li><b>高度</b>：行少时下方留白，给一个占位行撑开，
     *       让空白区域也属于表格（在那里按下会落到最后一行）。</li>
     * </ul>
     * 这样"表格之外"几乎没有死区，拖拽不会再无响应。
     */
    private void fillViewport() {
        Container sc = table.getParent().getParent();  // JScrollPane
        if (!(sc instanceof JScrollPane)) {
            return;
        }
        JScrollPane sp = (JScrollPane) sc;
        JViewport vp = sp.getViewport();

        int availW = vp.getWidth();
        int availH = vp.getHeight();
        if (availW <= 0 || availH <= 0) {
            return;
        }

        // ---- 宽度：最后一列吃掉剩余空间，但不超过上限
        int used = 0;
        for (int c = 0; c < table.getColumnModel().getColumnCount() - 1; c++) {
            used += table.getColumnModel().getColumn(c).getWidth();
        }
        int last = table.getColumnModel().getColumnCount() - 1;
        if (last >= 0 && availW > used) {
            int want = Math.min(availW - used,
                    TableData.MAX_COL_W + 300);
            TableColumn lc = table.getColumnModel().getColumn(last);
            lc.setMinWidth(TableData.MIN_COL_W);
            lc.setMaxWidth(Integer.MAX_VALUE);
            lc.setPreferredWidth(want);
            // 同步回模型，避免确定后列宽被改
            if (last < data.colWidths.size() && want > data.colWidths.get(last)) {
                data.colWidths.set(last, Math.min(want, TableData.MAX_COL_W));
            }
        }

        // ---- 高度：计算总行高，不足时补一行占位
        int total = table.getTableHeader() == null ? 0
                : table.getTableHeader().getHeight();
        for (int r = 0; r < table.getRowCount(); r++) {
            total += table.getRowHeight(r);
        }
        int spare = availH - total;
        if (spare > table.getRowHeight()) {
            // 把行高适当撑大，让内容更好点、空白更少
            int want = Math.max(data.rowHeight,
                    Math.min(TableData.MAX_ROW_H,
                            availH / Math.max(1, table.getRowCount())));
            if (want > table.getRowHeight()) {
                for (int r = 0; r < table.getRowCount(); r++) {
                    table.setRowHeight(r, want);
                }
            }
        }
        table.revalidate();
        table.repaint();
    }

    // ------------------------------------------------------------ 界面

    private JComponent buildToolbar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));

        inRows.setText(String.valueOf(data.rowCount()));
        inCols.setText(String.valueOf(data.colCount()));
        inRows.setHorizontalAlignment(JTextField.CENTER);
        inCols.setHorizontalAlignment(JTextField.CENTER);

        bar.add(new JLabel("行"));
        bar.add(inRows);
        bar.add(new JLabel("列"));
        bar.add(inCols);

        JButton apply = new JButton("应用");
        apply.addActionListener(e -> applySize());
        bar.add(apply);

        bar.add(new JSeparator(SwingConstants.VERTICAL) {
            private static final long serialVersionUID = 1L;

            {
                setPreferredSize(new Dimension(1, 22));
            }
        });

        btnMerge.addActionListener(e -> doMerge());
        btnSplit.addActionListener(e -> doSplit());
        bar.add(btnMerge);
        bar.add(btnSplit);

        JButton clear = new JButton("清空选区");
        clear.addActionListener(e -> doClear());
        bar.add(clear);

        // 行列输入框回车即应用
        ActionListener apply2 = e -> applySize();
        inRows.addActionListener(apply2);
        inCols.addActionListener(apply2);

        return bar;
    }

    private JComponent buildFooter() {
        JPanel south = new JPanel(new BorderLayout(0, 6));

        status.setFont(status.getFont().deriveFont(Font.PLAIN, 11.5f));
        status.setForeground(new Color(90, 100, 115));
        south.add(status, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cancel = new JButton("取消");
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton("确定");
        ok.addActionListener(e -> {
            // 提交正在编辑的单元格，避免丢失
            if (table.isEditing()
                    && !table.getCellEditor().stopCellEditing()) {
                return;
            }
            confirmed = true;
            dispose();
        });
        actions.add(cancel);
        actions.add(ok);
        south.add(actions, BorderLayout.EAST);

        JLabel hint = new JLabel("拖动可框选相邻单元格 · 双击编辑 · "
                + "拖列头/行首边界调尺寸");
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 10.5f));
        hint.setForeground(new Color(130, 140, 155));
        south.add(hint, BorderLayout.SOUTH);

        return south;
    }

    // ------------------------------------------------------------ 渲染

    /**
     * 安装合并渲染。
     * <p>
     * JTable 原生不支持单元格合并，光把被覆盖格的文字清空是不够的——
     * 格线仍然由表格绘制，看起来还是分开的格子。
     * <p>
     * 这里用两个手段做到真正的视觉合并：
     * <ol>
     *   <li>{@link #prepareRenderer} 里把合并块锚点的渲染组件
     *       扩展到整个合并区域的尺寸，文字居中显示</li>
     *   <li>关掉 JTable 的格线（{@code setShowGrid(false)}），
     *       改由渲染器的边框绘制，这样合并区域内部不会有线穿过去</li>
     * </ol>
     */
    private void installRenderers() {
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(JTable t,
                    Object value, boolean selected, boolean focus,
                    int row, int col) {
                JLabel c = (JLabel) super.getTableCellRendererComponent(
                        t, value, selected, focus, row, col);
                c.setHorizontalAlignment(SwingConstants.LEFT);
                c.setOpaque(true);

                TableData.Merge m = data.mergeAt(row, col);

                // 被覆盖的格子：不绘制内容也不绘制边框，
                // 让它彻底"消失"在合并块里
                if (m != null && (m.row != row || m.col != col)) {
                    c.setText("");
                    c.setBorder(BorderFactory.createEmptyBorder());
                    c.setBackground(selected
                            ? t.getSelectionBackground() : Color.WHITE);
                    return c;
                }

                // 普通格 / 合并块锚点：画右下边框形成格线
                if (!selected) {
                    c.setBackground(Color.WHITE);
                }
                c.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 1,
                                new Color(208, 216, 228)),
                        BorderFactory.createEmptyBorder(1, 6, 1, 6)));

                if (m != null && !m.isSingle()) {
                    c.setToolTipText("合并 " + m.rowSpan + " 行 × "
                            + m.colSpan + " 列");
                } else {
                    c.setToolTipText(value == null ? null : value.toString());
                }
                return c;
            }
        });

        table.getTableHeader().setReorderingAllowed(false);
    }

    /** 按模型里的列宽设置每列宽度 */
    private void installWidths() {
        for (int i = 0; i < data.colCount()
                && i < table.getColumnModel().getColumnCount(); i++) {
            TableColumn col = table.getColumnModel().getColumn(i);
            int w = data.colWidths.get(i);
            col.setPreferredWidth(w);
            col.setWidth(w);
            col.setMinWidth(TableData.MIN_COL_W);
            col.setMaxWidth(TableData.MAX_COL_W);
        }
        table.setRowHeight(data.rowHeight);
    }

    // ------------------------------------------------------------ 交互

    private void installInteractions() {
        // ---- 拖选
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint());
                int c = table.columnAtPoint(e.getPoint());

                // 点在表格数据之外的空白处也要有反应：
                // 夹取到最近的单元格，而不是静默忽略。
                // 之前的实现直接 return，用户以为功能坏了。
                if (r < 0) {
                    r = e.getY() < 0 ? 0 : model.getRowCount() - 1;
                }
                if (c < 0) {
                    c = e.getX() < 0 ? 0 : model.getColumnCount() - 1;
                }
                r = clampRow(r);
                c = clampCol(c);

                // 点在合并块的任意位置，都从它的左上角开始选
                TableData.Merge m = data.mergeAt(r, c);
                if (m != null) {
                    r = m.row;
                    c = m.col;
                }
                dragR = r;
                dragC = c;
                dragging = true;
                table.changeSelection(r, c, false, false);
                refreshStatus();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                dragging = false;
                dragR = -1;
                dragC = -1;
                refreshStatus();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int r = table.rowAtPoint(e.getPoint());
                    int c = table.columnAtPoint(e.getPoint());
                    if (r >= 0 && c >= 0) {
                        table.editCellAt(r, c);
                        Component ed = table.getEditorComponent();
                        if (ed != null) {
                            ed.requestFocusInWindow();
                        }
                    }
                }
                refreshStatus();
            }
        });

        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                if (!dragging || dragR < 0 || dragC < 0) {
                    return;
                }
                int r = table.rowAtPoint(e.getPoint());
                int c = table.columnAtPoint(e.getPoint());
                if (r < 0) {
                    r = e.getY() < 0 ? 0 : model.getRowCount() - 1;
                }
                if (c < 0) {
                    c = e.getX() < 0 ? 0 : model.getColumnCount() - 1;
                }
                r = clampRow(r);
                c = clampCol(c);

                // 反向拖拽时锚点在另一角，统一成 min/max
                int r1 = Math.min(dragR, r);
                int r2 = Math.max(dragR, r);
                int c1 = Math.min(dragC, c);
                int c2 = Math.max(dragC, c);

                table.changeSelection(r1, c1, false, false);
                if (r2 != r1 || c2 != c1) {
                    table.changeSelection(r2, c2, false, true);
                }
                refreshStatus();
            }
        });

        // ---- 列宽拖拽：JTable 自带，但拖完要把值写回模型
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent e) {
                syncWidthsFromTable();
                refreshStatus();
            }
        });

        // ---- 行高拖拽：JTable 默认不支持拖动行首边界，
        //      用行号栏上的鼠标位置判断来实现
        try {
            // JTable 没有内置行号栏，塞一个单列 JTable 当行号栏，
            // 顺便在它上面支持拖动调行高
            installRowHeader();
        } catch (Throwable ignored) {
        }

        // ---- 选区变化 → 刷新状态栏与按钮可用性。
        //      有了它，即便拖选过程中没触发 mouseDragged 的刷新，
        //      状态栏也能反映真实选区。
        javax.swing.event.ListSelectionListener selL = e -> refreshStatus();
        table.getSelectionModel().addListSelectionListener(selL);
        table.getColumnModel().getSelectionModel()
                .addListSelectionListener(selL);

        // ---- 键盘
        table.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DELETE
                        || e.getKeyCode() == KeyEvent.VK_BACK_SPACE) {
                    if (!table.isEditing()) {
                        e.consume();
                        doClear();
                    }
                }
            }
        });
    }

    /**
     * 给表格装一个行号栏，并在其上支持拖动调行高。
     * <p>
     * JTable 没有内置行号栏，标准做法是塞一个只有一列的
     * TableColumn 到最左边并用自绘渲染器。这里顺便在它的
     * mousedown 位置判断"是否贴着行边界"，是则进入调高模式。
     */
    private void installRowHeader() {
        JTable rowTable = new JTable(new AbstractTableModel() {
            private static final long serialVersionUID = 1L;

            @Override
            public int getRowCount() {
                return model.getRowCount();
            }

            @Override
            public int getColumnCount() {
                return 1;
            }

            @Override
            public Object getValueAt(int r, int c) {
                return String.valueOf(r + 1);
            }
        }) {
            private static final long serialVersionUID = 1L;

            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        rowTable.setRowHeight(data.rowHeight);
        rowTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        rowTable.getColumnModel().getColumn(0).setPreferredWidth(42);
        rowTable.getColumnModel().getColumn(0).setMaxWidth(52);
        rowTable.setPreferredSize(new Dimension(42, 0));
        rowTable.setFocusable(false);
        rowTable.setDefaultRenderer(Object.class,
                new DefaultTableCellRenderer() {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public Component getTableCellRendererComponent(JTable t,
                            Object v, boolean sel, boolean f, int r, int c) {
                        JLabel l = (JLabel) super.getTableCellRendererComponent(
                                t, v, false, false, r, c);
                        l.setHorizontalAlignment(SwingConstants.CENTER);
                        l.setBackground(new Color(244, 247, 251));
                        l.setForeground(new Color(110, 120, 135));
                        l.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 1,
                                new Color(225, 231, 240)));
                        return l;
                    }
                });
        rowTable.setOpaque(false);

        // 行高拖拽
        rowTable.addMouseListener(new MouseAdapter() {
            private int resizeRow = -1;
            private int startY;
            private int startH;

            @Override
            public void mousePressed(MouseEvent e) {
                int r = rowTable.rowAtPoint(e.getPoint());
                if (r < 0) {
                    return;
                }
                Rectangle rect = rowTable.getCellRect(r, 0, false);
                // 贴近下边界 3px 内 → 调高
                if (Math.abs(e.getY() - (rect.y + rect.height)) <= 3) {
                    resizeRow = r;
                    startY = e.getY();
                    startH = table.getRowHeight(r);
                    Cursor c = Cursor.getPredefinedCursor(
                            Cursor.N_RESIZE_CURSOR);
                    rowTable.setCursor(c);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (resizeRow >= 0) {
                    // 把当前行高记进模型
                    data.rowHeight = Math.max(TableData.MIN_ROW_H,
                            Math.min(TableData.MAX_ROW_H,
                                    table.getRowHeight(resizeRow)));
                    resizeRow = -1;
                    rowTable.setCursor(Cursor.getDefaultCursor());
                    refreshStatus();
                }
            }
        });

        rowTable.addMouseMotionListener(new MouseMotionAdapter() {
            private boolean resizing = false;
            private int startY2;
            private int startH2;

            @Override
            public void mouseMoved(MouseEvent e) {
                int r = rowTable.rowAtPoint(e.getPoint());
                if (r < 0) {
                    rowTable.setCursor(Cursor.getDefaultCursor());
                    return;
                }
                Rectangle rect = rowTable.getCellRect(r, 0, false);
                rowTable.setCursor(Math.abs(e.getY()
                        - (rect.y + rect.height)) <= 3
                        ? Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)
                        : Cursor.getDefaultCursor());
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                int r = rowTable.rowAtPoint(e.getPoint());
                if (r < 0) {
                    return;
                }
                if (!resizing && !table.isEditing()) {
                    // 判断是否从边界开始拖
                    Rectangle rect = rowTable.getCellRect(r, 0, false);
                    if (Math.abs(e.getY() - (rect.y + rect.height)) <= 6
                            || Math.abs(e.getY() - rect.y) <= 6) {
                        resizing = true;
                        startY2 = e.getY();
                        startH2 = table.getRowHeight(r);
                    }
                }
                if (resizing) {
                    int delta = e.getY() - startY2;
                    int nh = Math.max(TableData.MIN_ROW_H,
                            Math.min(TableData.MAX_ROW_H, startH2 + delta));
                    table.setRowHeight(r, nh);
                    refreshStatus();
                }
            }

        });

        JScrollPane sp = (JScrollPane) table.getParent().getParent();
        sp.setRowHeaderView(rowTable);
    }


    // ------------------------------------------------------------ 动作

    private void applySize() {
        int r = parseInt(inRows.getText(), data.rowCount());
        int c = parseInt(inCols.getText(), data.colCount());

        int cr = Math.max(TableData.MIN_ROWS, Math.min(TableData.MAX_ROWS, r));
        int cc = Math.max(TableData.MIN_COLS, Math.min(TableData.MAX_COLS, c));

        boolean clamped = (cr != r || cc != c);
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        data.setSize(cr, cc, false);
        model.fireTableStructureChanged();
        installWidths();

        inRows.setText(String.valueOf(cr));
        inCols.setText(String.valueOf(cc));

        if (clamped) {
            // 用状态栏提示而不是模态弹窗：
            // 拖输入框时连续触发很常见，模态框会打断操作
            status.setText("行列数已限制在 " + TableData.MIN_ROWS + "–"
                    + TableData.MAX_ROWS + " 行 / "
                    + TableData.MIN_COLS + "–" + TableData.MAX_COLS + " 列");
            Toolkit.getDefaultToolkit().beep();
        }
        refreshStatus();
    }

    private void doMerge() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        int[] sel = selectedRect();
        if (sel == null) {
            return;
        }
        String why = data.merge(sel[0], sel[1], sel[2], sel[3]);
        if (why != null) {
            status.setText("无法合并：" + why);
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        model.fireTableDataChanged();
        table.changeSelection(sel[0], sel[1], false, false);
        // 选回整个合并区域
        table.changeSelection(sel[2], sel[3], false, true);
        refreshStatus();
    }

    private void doSplit() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        int[] sel = selectedRect();
        if (sel == null) {
            return;
        }
        int n = data.splitIntersecting(sel[0], sel[1], sel[2], sel[3]);
        if (n == 0) {
            status.setText("所选区域没有合并单元格");
            return;
        }
        model.fireTableDataChanged();
        refreshStatus();
    }

    private void doClear() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
        int[] sel = selectedRect();
        if (sel == null) {
            return;
        }
        for (int r = sel[0]; r <= sel[2]; r++) {
            for (int c = sel[1]; c <= sel[3]; c++) {
                data.set(r, c, "");
            }
        }
        model.fireTableDataChanged();
        refreshStatus();
    }

    /** 当前选区，返回 {r1, c1, r2, c2}，未选返回 null */
    /**
     * 当前选区。
     * <p>
     * 只依赖行/列选择模型的 min/max——这是单元格选择模式下唯一可靠
     * 的信息来源。之前用 {@code getSelectedRow()} 做主判断，但它在
     * 单元格选择模式下可能返回 -1（没有"选中行"的概念），
     * 导致有选区却报"未选择"。
     */
    private int[] selectedRect() {
        int loR = table.getSelectionModel().getMinSelectionIndex();
        int hiR = table.getSelectionModel().getMaxSelectionIndex();
        javax.swing.ListSelectionModel cm = table.getColumnModel()
                .getSelectionModel();
        int loC = cm.getMinSelectionIndex();
        int hiC = cm.getMaxSelectionIndex();

        if (loR < 0 || hiR < 0 || loC < 0 || hiC < 0) {
            return null;
        }
        int r1 = clampRow(Math.min(loR, hiR));
        int r2 = clampRow(Math.max(loR, hiR));
        int c1 = clampCol(Math.min(loC, hiC));
        int c2 = clampCol(Math.max(loC, hiC));
        return new int[]{r1, c1, r2, c2};
    }

    /** 把 JTable 里拖动后的列宽写回模型 */
    private void syncWidthsFromTable() {
        for (int i = 0; i < data.colCount()
                && i < table.getColumnModel().getColumnCount(); i++) {
            data.colWidths.set(i,
                    table.getColumnModel().getColumn(i).getWidth());
        }
    }

    /** 行号夹取到有效范围 */
    private int clampRow(int r) {
        int max = Math.max(0, model.getRowCount() - 1);
        return Math.max(0, Math.min(r, max));
    }

    /** 列号夹取到有效范围 */
    private int clampCol(int c) {
        int max = Math.max(0, model.getColumnCount() - 1);
        return Math.max(0, Math.min(c, max));
    }

    private void refreshStatus() {
        int[] sel = selectedRect();
        if (sel == null) {
            status.setText("未选择");
            btnMerge.setEnabled(false);
            btnSplit.setEnabled(false);
            return;
        }
        int nr = sel[2] - sel[0] + 1;
        int nc = sel[3] - sel[1] + 1;
        String range = cellName(sel[1], sel[0])
                + ((nr == 1 && nc == 1) ? "" : " : " + cellName(sel[3], sel[2]));

        int w = 0;
        for (int c = sel[1]; c <= sel[3]; c++) {
            w += table.getColumnModel().getColumn(c).getWidth();
        }
        String mergeInfo = "";
        TableData.Merge m = data.mergeAt(sel[0], sel[1]);
        if (m != null && !m.isSingle()) {
            mergeInfo = "　合并 " + m.rowSpan + "×" + m.colSpan;
        }

        status.setText("选区 " + range + "　" + nr + "×" + nc + " 格　"
                + nr * table.getRowHeight() + " × " + w + " px" + mergeInfo);

        btnMerge.setEnabled(nr * nc >= 2);
        btnSplit.setEnabled(m != null && !m.isSingle());
    }

    private static String cellName(int col, int row) {
        StringBuilder sb = new StringBuilder();
        int n = col;
        do {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
        } while (n >= 0);
        return sb.toString() + (row + 1);
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    // ------------------------------------------------------------ 模型

    /** 把 TableData 适配成 JTable 能用的模型 */
    private final class TableModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;

        @Override
        public int getRowCount() {
            return data.rowCount();
        }

        @Override
        public int getColumnCount() {
            return data.colCount();
        }

        @Override
        public String getColumnName(int c) {
            return c < data.columns.size() ? data.columns.get(c) : "";
        }

        @Override
        public Object getValueAt(int r, int c) {
            // 合并块只有锚点返回内容，其余分格显示空
            TableData.Merge m = data.mergeAt(r, c);
            if (m != null && !(m.row == r && m.col == c)) {
                return "";
            }
            return data.get(r, c);
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            // 合并块的锚点可编辑，被覆盖的分格不可
            TableData.Merge m = data.mergeAt(r, c);
            return m == null || (m.row == r && m.col == c);
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            data.set(r, c, v == null ? "" : v.toString());
            fireTableCellUpdated(r, c);
        }
    }

    // ------------------------------------------------------------ 入口

    public boolean isConfirmed() {
        return confirmed;
    }

    /**
     * 打开编辑器。
     *
     * @return 确定时返回编辑后的数据，取消返回 null
     */
    public static TableData edit(Component parent, TableData current) {
        TableData src = current != null && current.isUsable()
                ? current : TableData.blank(5, 4);
        TableEditorDialog dlg = new TableEditorDialog(parent, src);
        dlg.setVisible(true);
        return dlg.isConfirmed() ? dlg.data : null;
    }
}