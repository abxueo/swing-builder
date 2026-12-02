package com.swingbuilder.designer;

import com.swingbuilder.model.WidgetSpec;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * 控件调色板 + 自定义拖拽源。
 * <p>
 * 拖拽不走 TransferHandler，而是自己接管鼠标：按下记录，移动超阈值后
 * 调 {@link DragContext#begin} 弹出幽灵窗，松手时把屏幕坐标交给画布判定落点。
 */
public class PalettePanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final int DRAG_THRESHOLD = 4;

    private final DesignerCanvas canvas;

    public PalettePanel(DesignerCanvas canvas) {
        this.canvas = canvas;
        setLayout(new BorderLayout());
        setBackground(new Color(252, 252, 253));

        JPanel list = new JPanel();
        list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
        list.setBackground(new Color(252, 252, 253));
        list.setBorder(new EmptyBorder(6, 8, 12, 8));

        for (String cat : WidgetSpec.categories()) {
            list.add(categoryHeader(cat));
            List<WidgetSpec> specs = WidgetSpec.inCategory(cat);
            for (WidgetSpec s : specs) {
                list.add(new PaletteItem(s));
            }
        }

        JScrollPane sp = new JScrollPane(list);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        add(sp, BorderLayout.CENTER);

        JLabel hint = new JLabel("拖拽控件到右侧画布");
        hint.setFont(hint.getFont().deriveFont(Font.PLAIN, 11f));
        hint.setForeground(new Color(140, 145, 155));
        hint.setBorder(new EmptyBorder(6, 10, 8, 10));
        add(hint, BorderLayout.SOUTH);
    }

    public PalettePanel() {
        this(null);
    }

    private JComponent categoryHeader(String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 11.5f));
        l.setForeground(new Color(110, 118, 130));
        l.setBorder(new EmptyBorder(12, 2, 5, 2));
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    /**
     * 单个可拖拽素材条目。
     */
    private class PaletteItem extends JPanel {
        private static final long serialVersionUID = 1L;

        private final WidgetSpec spec;
        private Point pressPoint;
        private boolean dragging;
        private boolean hover;

        PaletteItem(WidgetSpec spec) {
            this.spec = spec;
            setLayout(new FlowLayout(FlowLayout.LEFT, 6, 3));
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
            setBorder(BorderFactory.createEmptyBorder(1, 2, 1, 2));

            JLabel icon = new JLabel() {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(new Color(28, 132, 238, 32));
                    g2.fillRoundRect(0, 1, 15, 15, 4, 4);
                    g2.setColor(new Color(28, 132, 238, 170));
                    g2.drawRoundRect(0, 1, 15, 15, 4, 4);
                    g2.dispose();
                }
            };
            icon.setPreferredSize(new Dimension(16, 17));

            JLabel name = new JLabel(spec.label);
            name.setFont(name.getFont().deriveFont(Font.PLAIN, 12f));
            name.setForeground(new Color(45, 50, 60));

            add(icon);
            add(name);

            installCustomDrag();
        }

        private void installCustomDrag() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    pressPoint = e.getPoint();
                    dragging = false;
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (dragging) {
                        Point screen = e.getLocationOnScreen();
                        DragContext.update(screen);
                        // 先结束拖拽状态再落点，保证画布拿到干净的上下文
                        DragContext.end();
                        if (canvas != null) {
                            com.swingbuilder.model.WidgetNode node =
                                    canvas.dropWidget(spec, screen);
                            if (node != null) {
                                boolean touched = false;
                                // 单选/复选：最关键的是"属于哪一组"。
                                // 单选框不分组成不了互斥，等于废控件。
                                if (com.swingbuilder.model.WidgetNode
                                        .isGroupable(spec.type)) {
                                    // 先把推荐组填上，弹窗里预选好，用户直接回车即可
                                    node.groupName = com.swingbuilder.ide
                                            .GroupDialog.suggestGroup(
                                                    canvas.getModel(),
                                                    spec.type);
                                    // 只列出同类型的组：单选管互斥、
                                    // 复选只是归类，两类混在一起会误导
                                    touched = com.swingbuilder.ide
                                            .GroupDialog.edit(canvas, node,
                                                    com.swingbuilder.ide
                                                            .GroupDialog
                                                            .collectGroupsFor(
                                                                    canvas.getModel(),
                                                                    spec.type));
                                } else if (com.swingbuilder.model.WidgetNode
                                        .supportsItems(spec.type)) {
                                    // 下拉框/列表/表：需要预置条目内容，
                                    // 否则生成的是个空控件，还得手改代码
                                    touched = com.swingbuilder.ide
                                            .ItemEditorDialog
                                            .edit(canvas, node);
                                }
                                if (touched) {
                                    canvas.notifyModelChanged();
                                }
                                canvas.repaint();
                            }
                        }
                    }
                    dragging = false;
                    pressPoint = null;
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override
                public void mouseDragged(MouseEvent e) {
                    if (pressPoint == null) {
                        return;
                    }
                    if (!dragging) {
                        int dx = Math.abs(e.getX() - pressPoint.x);
                        int dy = Math.abs(e.getY() - pressPoint.y);
                        if (dx > DRAG_THRESHOLD || dy > DRAG_THRESHOLD) {
                            dragging = true;
                            DragContext.begin(spec, e.getLocationOnScreen());
                        }
                    } else {
                        DragContext.update(e.getLocationOnScreen());
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (hover) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(28, 132, 238, 22));
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 6, 6);
                g2.dispose();
            }
            super.paintComponent(g);
        }
    }
}