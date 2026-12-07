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

        refreshStatus();
        SwingUtilities.invokeLater(() -> {
            if (model.getRowCount() > 0 && model.getColumnCount() > 0) {
                table.changeSelection(0, 0, false, false);
            }
        });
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

    private void installRenderers() {
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            private static final long serialVersionUID = 1L;

            @Override
            public Component getTableCellRendererComponent(JTable t,
                    Object value, boolean selected, boolean focus,
                    int row, int col) {
                JLabel c = (JLabel) super.getTableCellRendererComponent(
                        t, value, selected, focus, row, col);
                c.setBorder(new EmptyBorder(1, 6, 1, 6));

                // 被合并覆盖的格子：画成浅灰底，视觉上"属于"合并块
                if (!data.isMergeAnchor(row, col) && data.mergeAt(row, col) != null) {
                    if (!selected) {
                        c.setBackground(new Color(246, 248, 251));
                    }
                    c.setText("");
                } else if (!selected) {
                    c.setBackground(Color.WHITE);
                }

                // 合并块左上角加标记，让用户看出这里有合并
                TableData.Merge m = data.mergeAt(row, col);
                if (m != null && m.row == row && m.col == col && !m.isSingle()) {
                    String txt = value == null ? "" : value.toString();
                    c.setText(txt);
                    c.setToolTipText("合并 " + m.rowSpan + " 行 × "
                            + m.colSpan + " 列");
                } else {
                    c.setToolTipText(value == null ? null : value.toString());
                }
                return c;
            }
        });

        // 表头：列名 + 序号，方便定位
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
                if (r < 0 || c < 0) {
                    return;
                }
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
                r = Math.max(0, Math.min(r, model.getRowCount() - 1));
                c = Math.max(0, Math.min(c, model.getColumnCount() - 1));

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
    private int[] selectedRect() {
        int r1 = table.getSelectedRow();
        int c1 = table.getSelectedColumn();
        int r2 = table.getSelectionModel().getMaxSelectionIndex();
        int c2 = table.getColumnModel().getSelectionModel()
                .getMaxSelectionIndex();

        if (r1 < 0 || c1 < 0) {
            return null;
        }
        int loR = table.getSelectionModel().getMinSelectionIndex();
        int loC = table.getColumnModel().getSelectionModel()
                .getMinSelectionIndex();
        r1 = loR < 0 ? r1 : loR;
        c1 = loC < 0 ? c1 : loC;
        r2 = r2 < 0 ? r1 : r2;
        c2 = c2 < 0 ? c1 : c2;

        r1 = Math.max(0, Math.min(r1, data.rowCount() - 1));
        c1 = Math.max(0, Math.min(c1, data.colCount() - 1));
        r2 = Math.max(0, Math.min(r2, data.rowCount() - 1));
        c2 = Math.max(0, Math.min(c2, data.colCount() - 1));
        return new int[]{Math.min(r1, r2), Math.min(c1, c2),
                Math.max(r1, r2), Math.max(c1, c2)};
    }

    /** 把 JTable 里拖动后的列宽写回模型 */
    private void syncWidthsFromTable() {
        for (int i = 0; i < data.colCount()
                && i < table.getColumnModel().getColumnCount(); i++) {
            data.colWidths.set(i,
                    table.getColumnModel().getColumn(i).getWidth());
        }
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