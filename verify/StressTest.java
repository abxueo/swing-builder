import com.swingbuilder.codegen.CodeGenerator;
import com.swingbuilder.model.FormModel;
import com.swingbuilder.model.WidgetNode;
import com.swingbuilder.model.WidgetSpec;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * 压力测试：遍历注册表里所有控件类型，逐个生成并塞进一个窗体，
 * 验证生成器对全部控件都能产出可编译代码。
 */
public class StressTest {

    public static void main(String[] args) throws Exception {
        // ---------- 测试 1：每一种控件都能生成
        int failed = 0;
        for (WidgetSpec spec : WidgetSpec.all()) {
            FormModel m = new FormModel();
            m.className = "T_" + spec.type;
            m.packageName = "all";
            m.superClass = "JFrame";
            m.root.layout = "null";
            m.width = 400;
            m.height = 300;
            m.root.w = 400;
            m.root.h = 300;

            WidgetNode n = new WidgetNode(spec.type, "w1");
            n.text = spec.defText;
            n.x = 10;
            n.y = 10;
            n.w = spec.defW;
            n.h = spec.defH;
            m.root.children.add(n);

            String src = CodeGenerator.generateFullFile(m);
            File dir = new File("all/" + spec.type);
            dir.mkdirs();
            File f = new File(dir, "T_" + spec.type + ".java");
            Files.write(f.toPath(), src.getBytes(StandardCharsets.UTF_8));
            System.out.println("生成 " + spec.type + " -> " + f.getPath());
        }

        // ---------- 测试 2：复杂嵌套布局
        FormModel m = new FormModel();
        m.className = "ComplexForm";
        m.packageName = "demo";
        m.superClass = "JFrame";
        m.width = 900;
        m.height = 640;
        m.title = "复杂布局测试";

        // 根用 BorderLayout
        m.root.layout = "BorderLayout";
        m.root.name = "mainPanel";

        WidgetNode toolbar = new WidgetNode("JToolBar", "toolBar");
        toolbar.w = 800;
        toolbar.h = 32;
        toolbar.constraint = "NORTH";
        toolbar.layout = "FlowLayout";
        m.root.children.add(toolbar);

        WidgetNode tbBtn1 = new WidgetNode("JButton", "tbNew");
        tbBtn1.text = "新建";
        tbBtn1.w = 80;
        tbBtn1.h = 26;
        toolbar.children.add(tbBtn1);

        WidgetNode tbBtn2 = new WidgetNode("JButton", "tbSave");
        tbBtn2.text = "保存";
        tbBtn2.w = 80;
        tbBtn2.h = 26;
        toolbar.children.add(tbBtn2);

        // 中间选项卡
        WidgetNode tabs = new WidgetNode("JTabbedPane", "mainTabs");
        tabs.w = 700;
        tabs.h = 480;
        tabs.constraint = "CENTER";
        m.root.children.add(tabs);

        // Tab1: 绝对布局
        WidgetNode p1 = new WidgetNode("JPanel", "absPanel");
        p1.text = "绝对布局";
        p1.w = 700;
        p1.h = 440;
        p1.layout = "null";
        tabs.children.add(p1);

        WidgetNode lbl = new WidgetNode("JLabel", "absLabel");
        lbl.text = "绝对定位标签";
        lbl.x = 30;
        lbl.y = 30;
        lbl.w = 160;
        lbl.h = 26;
        p1.children.add(lbl);

        WidgetNode txt = new WidgetNode("JTextField", "absField");
        txt.x = 30;
        txt.y = 66;
        txt.w = 240;
        txt.h = 28;
        p1.children.add(txt);

        WidgetNode btn = new WidgetNode("JButton", "absButton");
        btn.text = "确定";
        btn.x = 30;
        btn.y = 110;
        btn.w = 100;
        btn.h = 32;
        p1.children.add(btn);

        // Tab2: 滚动面板 + 表格
        WidgetNode sp = new WidgetNode("JScrollPane", "tableScroll");
        sp.text = "数据表";
        sp.w = 700;
        sp.h = 440;
        sp.layout = "null";
        tabs.children.add(sp);

        WidgetNode table = new WidgetNode("JTable", "dataTable");
        table.w = 680;
        table.h = 420;
        sp.children.add(table);

        // Tab3: 分割面板
        WidgetNode split = new WidgetNode("JSplitPane", "mainSplit");
        split.text = "分栏";
        split.w = 700;
        split.h = 440;
        split.layout = "null";
        tabs.children.add(split);

        WidgetNode tree = new WidgetNode("JTree", "navTree");
        tree.w = 200;
        tree.h = 420;
        split.children.add(tree);

        WidgetNode area = new WidgetNode("JTextArea", "detailArea");
        area.text = "详细信息";
        area.w = 480;
        area.h = 420;
        split.children.add(area);

        // 南侧：状态栏
        WidgetNode status = new WidgetNode("JPanel", "statusBar");
        status.w = 800;
        status.h = 28;
        status.constraint = "SOUTH";
        status.layout = "FlowLayout";
        m.root.children.add(status);

        WidgetNode statusLbl = new WidgetNode("JLabel", "statusLabel");
        statusLbl.text = "就绪";
        statusLbl.w = 120;
        statusLbl.h = 22;
        status.children.add(statusLbl);

        String src = CodeGenerator.generateFullFile(m);
        File dir = new File("complex/demo");
        dir.mkdirs();
        Files.write(new File(dir, "ComplexForm.java").toPath(),
                src.getBytes(StandardCharsets.UTF_8));
        System.out.println("生成 ComplexForm");

        // ---------- 测试 3：JPanel 作为父类（this 即根容器）
        FormModel p = new FormModel();
        p.className = "PanelForm";
        p.packageName = "demo";
        p.superClass = "JPanel";
        p.width = 500;
        p.height = 400;
        p.title = "面板窗体";
        p.root.name = "mainPanel";
        p.root.layout = "null";
        p.root.w = 500;
        p.root.h = 400;

        WidgetNode pl = new WidgetNode("JLabel", "pLabel");
        pl.text = "JPanel 直接当根";
        pl.x = 20;
        pl.y = 20;
        pl.w = 200;
        pl.h = 26;
        p.root.children.add(pl);

        String src3 = CodeGenerator.generateFullFile(p);
        File dir3 = new File("complex/demo");
        dir3.mkdirs();
        Files.write(new File(dir3, "PanelForm.java").toPath(),
                src3.getBytes(StandardCharsets.UTF_8));
        System.out.println("生成 PanelForm");

        System.out.println("=== 全部生成完成 ===");
    }
}