import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * 把设计画布渲染成 PNG，用于视觉验收。
 */
public class RenderTest {
    public static void main(String[] args) throws Exception {
        FormModel m = new FormModel();
        m.className = "LoginForm";
        m.width = 640;
        m.height = 460;
        m.root.layout = "null";
        m.root.w = 640;
        m.root.h = 460;

        add(m.root, "JLabel", "titleLabel", "用户登录", 40, 24, 200, 34);
        add(m.root, "JLabel", "userLabel", "账号:", 48, 84, 60, 28);
        add(m.root, "JTextField", "userField", "", 112, 84, 240, 28);
        add(m.root, "JLabel", "passLabel", "密码:", 48, 126, 60, 28);
        add(m.root, "JPasswordField", "passField", "", 112, 126, 240, 28);
        add(m.root, "JCheckBox", "rememberBox", "记住我", 112, 166, 100, 26);
        add(m.root, "JButton", "loginButton", "登录", 112, 204, 100, 34);
        add(m.root, "JButton", "cancelButton", "取消", 252, 204, 100, 34);

        WidgetNode panel = new WidgetNode("JPanel", "statusPanel");
        panel.x = 40;
        panel.y = 260;
        panel.w = 420;
        panel.h = 90;
        panel.layout = "null";
        m.root.children.add(panel);
        add(panel, "JProgressBar", "loadBar", "", 12, 14, 380, 20);
        add(panel, "JComboBox", "roleCombo", "", 12, 46, 160, 28);

        add(m.root, "JTextArea", "noteArea", "备注信息", 40, 366, 420, 60);

        final DesignerCanvas canvas = new DesignerCanvas();
        canvas.setModel(m);
        canvas.setSize(680, 500);

        SwingUtilities.invokeAndWait(() -> {
            canvas.doLayout();
            BufferedImage img = new BufferedImage(680, 500, BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = img.createGraphics();
            canvas.paint(g);
            g.dispose();
            try {
                ImageIO.write(img, "png", new File("designer-preview.png"));
                System.out.println("已生成 designer-preview.png");
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        System.exit(0);
    }

    static void add(WidgetNode parent, String type, String name, String text,
                    int x, int y, int w, int h) {
        WidgetNode n = new WidgetNode(type, name);
        n.text = text;
        n.x = x;
        n.y = y;
        n.w = w;
        n.h = h;
        n.layout = "null";
        parent.children.add(n);
    }
}