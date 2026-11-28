package com.swingbuilder.designer;

import com.swingbuilder.model.WidgetSpec;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;

/**
 * 自定义拖拽上下文。
 * <p>
 * 不用 Swing 内置 TransferHandler，而是自己维护「正在拖谁」的状态，
 * 并弹出一个跟随光标的幽灵窗（JWindow），落点由 {@link DesignerCanvas} 判定。
 * 这样拖拽全程完全可控：幽灵图样式、吸附预览线、松手落点都能自定义。
 */
public final class DragContext {

    private static WidgetSpec pending;
    private static String paletteLabel;
    private static GhostWindow ghost;
    private static Point lastPoint;

    private DragContext() {
    }

    /** 是否正处于拖拽中 */
    public static boolean isDragging() {
        return pending != null;
    }

    public static WidgetSpec getPending() {
        return pending;
    }

    /** 开始拖拽：记录素材并弹出幽灵窗 */
    public static void begin(WidgetSpec spec, Point screenPoint) {
        pending = spec;
        paletteLabel = spec.label;
        lastPoint = screenPoint;
        ghost = new GhostWindow(spec);
        ghost.setLocation(screenPoint.x + 14, screenPoint.y + 12);
        ghost.setVisible(true);
    }

    /** 拖拽移动：幽灵窗跟手 */
    public static void update(Point screenPoint) {
        lastPoint = screenPoint;
        if (ghost != null) {
            ghost.setLocation(screenPoint.x + 14, screenPoint.y + 12);
        }
    }

    /** 结束拖拽，返回被拖的控件描述（可能为 null） */
    public static WidgetSpec end() {
        WidgetSpec result = pending;
        pending = null;
        paletteLabel = null;
        if (ghost != null) {
            ghost.dispose();
            ghost = null;
        }
        return result;
    }

    /** 放弃拖拽（按 ESC） */
    public static void cancel() {
        pending = null;
        paletteLabel = null;
        if (ghost != null) {
            ghost.dispose();
            ghost = null;
        }
    }

    public static Point getLastPoint() {
        return lastPoint;
    }

    // ------------------------------------------------------------- 幽灵窗

    /**
     * 跟随光标的半透明幽灵窗，展示控件名称与图标色块。
     */
    private static class GhostWindow extends JWindow {
        private static final long serialVersionUID = 1L;

        private final WidgetSpec spec;

        GhostWindow(WidgetSpec spec) {
            super((Window) null);
            this.spec = spec;
            setBackground(new Color(0, 0, 0, 0));
            Dimension d = new Dimension(168, 34);
            setSize(d);
            setAlwaysOnTop(true);
            setFocusable(false);
            setFocusableWindowState(false);
        }

        @Override
        public void paint(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(255, 255, 255, 235));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
            g2.setColor(new Color(28, 132, 238));
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);

            g2.setColor(new Color(28, 132, 238, 40));
            g2.fillRoundRect(6, 7, 20, 20, 6, 6);
            g2.setColor(new Color(28, 132, 238));
            g2.drawRoundRect(6, 7, 20, 20, 6, 6);

            g2.setFont(getFont().deriveFont(Font.PLAIN, 12f));
            g2.setColor(new Color(30, 30, 30));
            g2.drawString(paletteText(), 32, 21);
            g2.dispose();
        }

        private String paletteText() {
            String s = spec.label;
            return s.length() > 16 ? s.substring(0, 15) + "…" : s;
        }
    }
}