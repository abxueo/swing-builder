import com.swingbuilder.designer.DesignerCanvas;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * 渲染三种场景，验证网格显示与非 null 布局的真实呈现。
 */
public class RenderLayouts {

    public static void main(String[] args) throws Exception {
        renderBorder();
        renderGrid();
        System.out.println("渲染完成");
        System.exit(0);
    }

    static void renderBorder() throws Exception {
        FormModel m = new FormModel();
        m.className = "BorderDemo";
        m.width = 620;
        m.height = 460;
        m.root.layout = "null";
        m.root.w = 620;
        m.root.h = 460;

        // 上部：一个用 BorderLayout 的面板
        WidgetNode panel = new WidgetNode("JPanel", "borderPanel");
        panel.x = 20;
        panel.y = 20;
        panel.w = 560;
        panel.h = 260;
        panel.layout = "BorderLayout";
        m.root.children.add(panel);

        WidgetNode north = new WidgetNode("JButton", "topBar");
        north.text = "顶部工具栏 (NORTH)";
        north.w = 560;
        north.h = 36;
        north.constraint = "NORTH";
        panel.children.add(north);

        WidgetNode center = new WidgetNode("JTextArea", "contentArea");
        center.text = "中间区域 (CENTER) 自动撑满剩余空间";
        center.w = 560;
        center.h = 160;
        center.constraint = "CENTER";
        panel.children.add(center);

        WidgetNode south = new WidgetNode("JLabel", "statusText");
        south.text = "底部状态栏 (SOUTH)";
        south.w = 560;
        south.h = 28;
        south.constraint = "SOUTH";
        panel.children.add(south);

        // 下部：null 布局的可自由拖动控件
        WidgetNode freeBtn = new WidgetNode("JButton", "freeButton");
        freeBtn.text = "绝对定位按钮";
        freeBtn.x = 20;
        freeBtn.y = 300;
        freeBtn.w = 140;
        freeBtn.h = 34;
        m.root.children.add(freeBtn);

        save(m, "preview-border.png", 660, 500);
    }

    static void renderGrid() throws Exception {
        FormModel m = new FormModel();
        m.className = "GridDemo";
        m.width = 620;
        m.height = 420;
        m.root.layout = "null";
        m.root.w = 620;
        m.root.h = 420;

        WidgetNode panel = new WidgetNode("JPanel", "gridPanel");
        panel.x = 20;
        panel.y = 20;
        panel.w = 560;
        panel.h = 340;
        panel.layout = "GridLayout";
        panel.gridRows = 2;
        panel.gridCols = 3;
        m.root.children.add(panel);

        String[] names = {"btn1", "btn2", "btn3", "btn4", "btn5", "btn6"};
        for (int i = 0; i < 6; i++) {
            WidgetNode b = new WidgetNode("JButton", names[i]);
            b.text = "按钮" + (i + 1);
            b.w = 180;
            b.h = 60;
            panel.children.add(b);
        }

        save(m, "preview-grid.png", 660, 460);
    }

    static void save(FormModel m, String file, int w, int h) throws Exception {
        final DesignerCanvas canvas = new DesignerCanvas();
        canvas.setModel(m);
        canvas.setSize(w, h);
        SwingUtilities.invokeAndWait(() -> {
            canvas.doLayout();
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            canvas.paint(g);
            g.dispose();
            try {
                ImageIO.write(img, "png", new File(file));
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
    }
}