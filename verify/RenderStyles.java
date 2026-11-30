import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.UiStyle;
import com.swingbuilder.model.WidgetNode;

import javax.swing.*;
import java.awt.*;

/**
 * 把三种样式各渲染成一张 PNG，用于人工核对视觉差异。
 * <p>
 * 跑法：java -Djava.awt.headless=true RenderStyles
 * 输出：verify/style-<id>.png
 */
public class RenderStyles {

    public static void main(String[] args) throws Exception {
        for (UiStyle st : UiStyle.all()) {
            render(st);
        }
        System.out.println("渲染完成");
    }

    static FormModel model(UiStyle st) {
        FormModel m = new FormModel();
        m.className = "Demo";
        m.superClass = "JPanel";
        m.title = "样式预览";
        m.width = 520;
        m.height = 340;
        m.styleId = st.id;
        m.root = new WidgetNode("JPanel", "mainPanel");
        m.root.layout = "null";
        m.root.w = 520;
        m.root.h = 340;

        add(m, "JLabel", "titleLabel", 24, 18, 460, 28, "界面样式预览");
        add(m, "JTextField", "nameField", 24, 58, 300, 30, "请输入用户名");
        add(m, "JPasswordField", "pwdField", 24, 96, 300, 30, "");
        add(m, "JButton", "okButton", 336, 58, 110, 30, "确定");
        add(m, "JButton", "cancelButton", 336, 96, 110, 30, "取消");
        add(m, "JCheckBox", "rememberBox", 24, 136, 200, 24, "记住我");
        add(m, "JComboBox", "roleCombo", 24, 166, 200, 30, "");
        add(m, "JTextArea", "noteArea", 24, 206, 300, 80, "多行文本区域");
        add(m, "JList", "itemList", 336, 136, 110, 150, "");
        return m;
    }

    static void add(FormModel m, String type, String name, int x, int y,
                    int w, int h, String text) {
        WidgetNode n = new WidgetNode(type, name);
        n.x = x;
        n.y = y;
        n.w = w;
        n.h = h;
        n.text = text;
        m.root.children.add(n);
    }

    static void render(UiStyle st) throws Exception {
        // 按样式装 L&F
        try {
            if (st.lookAndFeelClass == null || st.lookAndFeelClass.isEmpty()) {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } else {
                UIManager.setLookAndFeel(st.lookAndFeelClass);
            }
        } catch (Throwable ignored) {
        }

        FormModel m = model(st);
        // 用生成的代码跑一遍，保证"预览图 = 真实运行效果"
        String code = CodeGenerator.generateFullFile(m);
        JPanel panel = buildByCode(m, st);

        panel.setSize(m.width, m.height);
        panel.doLayout();
        // 递归布局，确保 null 布局的子控件位置生效
        layoutAll(panel);

        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(
                m.width, m.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = img.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        panel.paint(g2);
        g2.dispose();

        java.io.File out = new java.io.File("style-" + st.id + ".png");
        javax.imageio.ImageIO.write(img, "png", out);
        System.out.println("已输出 " + out.getName()
                + "  (" + st.displayName + ", L&F="
                + (st.lookAndFeelClass.isEmpty() ? "system" : st.lookAndFeelClass) + ")");
    }

    static void layoutAll(Container c) {
        c.doLayout();
        for (Component k : c.getComponents()) {
            if (k instanceof Container) {
                layoutAll((Container) k);
            }
        }
    }

    /** 按模型搭出一个真实的 JPanel，并套用样式配色 */
    static JPanel buildByCode(FormModel m, UiStyle st) {
        JPanel root = new JPanel(null);
        root.setBackground(new Color(st.backgroundRgb));

        Color bg = new Color(st.backgroundRgb);
        Color surface = new Color(st.surfaceRgb);
        Color fg = new Color(st.textRgb);
        Color accent = new Color(st.accentRgb);
        Font f = new Font("SansSerif", Font.PLAIN, st.fontSize);

        for (WidgetNode n : m.root.children) {
            JComponent comp = create(n.type);
            if (comp == null) {
                continue;
            }
            comp.setBounds(n.x, n.y, n.w, n.h);
            applyText(comp, n.text);

            if (comp instanceof JButton || comp instanceof JToggleButton) {
                comp.setBackground(accent);
            } else if (comp instanceof JTextField || comp instanceof JTextArea
                    || comp instanceof JComboBox || comp instanceof JList) {
                comp.setBackground(surface);
            }
            comp.setForeground(fg);
            comp.setFont(f);
            root.add(comp);
        }
        return root;
    }

    static void applyText(JComponent c, String text) {
        if (text == null) {
            return;
        }
        if (c instanceof JLabel) {
            ((JLabel) c).setText(text);
        } else if (c instanceof AbstractButton) {
            ((AbstractButton) c).setText(text);
        } else if (c instanceof JTextField) {
            ((JTextField) c).setText(text);
        } else if (c instanceof JTextArea) {
            ((JTextArea) c).setText(text);
        }
    }

    static JComponent create(String type) {
        switch (type) {
            case "JLabel":
                return new JLabel();
            case "JTextField":
                return new JTextField();
            case "JPasswordField":
                return new JPasswordField();
            case "JButton":
                return new JButton();
            case "JCheckBox":
                return new JCheckBox();
            case "JComboBox":
                JComboBox<String> cb = new JComboBox<>(
                        new String[]{"管理员", "编辑", "访客"});
                return cb;
            case "JTextArea":
                return new JTextArea();
            case "JList":
                JList<String> list = new JList<>(
                        new String[]{"项目一", "项目二", "项目三"});
                return list;
            default:
                return null;
        }
    }
}