import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 校验插件实际调用的「构造器 / 方法」在目标 IDEA 里签名是否一致。
 * 类存在但方法签名变了，同样会抛 NoSuchMethodError，这是更隐蔽的风险。
 * <p>
 * 用法: java SignatureProbe <plugin.jar> <ideaHome>
 */
public class SignatureProbe {

    static int pass = 0;
    static int fail = 0;

    public static void main(String[] args) throws Exception {
        File plugin = new File(args[0]);
        File ideaHome = new File(args[1]);

        List<URL> urls = new ArrayList<>();
        urls.add(plugin.toURI().toURL());
        for (File f : new File(ideaHome, "lib").listFiles()) {
            if (f.getName().endsWith(".jar")) {
                urls.add(f.toURI().toURL());
            }
        }
        File javaLib = new File(ideaHome, "plugins/java/lib");
        if (javaLib.isDirectory()) {
            for (File f : javaLib.listFiles()) {
                if (f.getName().endsWith(".jar")) {
                    urls.add(f.toURI().toURL());
                }
            }
        }

        URLClassLoader cl = new URLClassLoader(urls.toArray(new URL[0]),
                SignatureProbe.class.getClassLoader());

        System.out.println("目标 IDE: " + ideaHome.getName());
        System.out.println("=====================================");

        // ---- 插件实际用到的构造器
        ctor(cl, "com.intellij.ui.JBSplitter", boolean.class, float.class);
        ctor(cl, "com.intellij.ui.components.JBLabel", String.class);
        ctor(cl, "com.intellij.ui.components.JBTextField");
        ctor(cl, "com.intellij.ui.components.JBScrollPane", java.awt.Component.class);

        // ---- 插件实际用到的方法
        method(cl, "com.intellij.ui.JBSplitter", "setFirstComponent",
                javax.swing.JComponent.class);
        method(cl, "com.intellij.ui.JBSplitter", "setSecondComponent",
                javax.swing.JComponent.class);

        method(cl, "com.intellij.ui.content.ContentFactory", "getInstance");
        method(cl, "com.intellij.ui.content.ContentFactory", "createContent",
                javax.swing.JComponent.class, String.class, boolean.class);

        method(cl, "com.intellij.openapi.wm.ToolWindowFactory",
                "createToolWindowContent",
                cl.loadClass("com.intellij.openapi.project.Project"),
                cl.loadClass("com.intellij.openapi.wm.ToolWindow"));

        method(cl, "com.intellij.openapi.components.Service", "value");

        method(cl, "com.intellij.openapi.fileEditor.FileEditorManager",
                "getSelectedTextEditor");
        method(cl, "com.intellij.openapi.fileEditor.FileEditorManager",
                "getSelectedFiles");
        method(cl, "com.intellij.openapi.fileEditor.FileEditorManager",
                "openFile", cl.loadClass("com.intellij.openapi.vfs.VirtualFile"), boolean.class);
        method(cl, "com.intellij.openapi.fileEditor.FileDocumentManager",
                "getDocument", cl.loadClass("com.intellij.openapi.vfs.VirtualFile"));
        method(cl, "com.intellij.openapi.project.Project",
                "getService", Class.class);
        method(cl, "com.intellij.openapi.actionSystem.AnActionEvent",
                "getProject");

        method(cl, "com.intellij.openapi.vfs.VirtualFile", "findChild", String.class);
        method(cl, "com.intellij.openapi.vfs.VirtualFile", "createChildData",
                Object.class, String.class);
        method(cl, "com.intellij.openapi.vfs.VirtualFile", "setBinaryContent",
                byte[].class);

        System.out.println("=====================================");
        System.out.println("通过: " + pass + "   失败: " + fail);
        System.exit(fail > 0 ? 1 : 0);
    }

    static void ctor(ClassLoader cl, String cn, Class<?>... params) {
        String desc = cn.substring(cn.lastIndexOf('.') + 1) + "("
                + Arrays.stream(params).map(Class::getSimpleName)
                .reduce((a, b) -> a + "," + b).orElse("") + ")";
        try {
            Class<?> c = cl.loadClass(cn);
            Constructor<?> ct = c.getConstructor(params);
            pass++;
            System.out.println("  OK    构造器 " + desc);
        } catch (NoSuchMethodException e) {
            fail++;
            System.out.println("  FAIL  构造器缺失 " + desc);
        } catch (Throwable t) {
            fail++;
            System.out.println("  FAIL  构造器 " + desc + " -> " + t);
        }
    }

    static void method(ClassLoader cl, String cn, String mn, Class<?>... params) {
        String desc = cn.substring(cn.lastIndexOf('.') + 1) + "." + mn + "("
                + Arrays.stream(params).map(Class::getSimpleName)
                .reduce((a, b) -> a + "," + b).orElse("") + ")";
        try {
            Class<?> c = cl.loadClass(cn);
            Method m = c.getMethod(mn, params);
            pass++;
            System.out.println("  OK    方法 " + desc);
        } catch (NoSuchMethodException e) {
            fail++;
            System.out.println("  FAIL  方法缺失 " + desc);
        } catch (Throwable t) {
            fail++;
            System.out.println("  FAIL  方法 " + desc + " -> " + t);
        }
    }
}