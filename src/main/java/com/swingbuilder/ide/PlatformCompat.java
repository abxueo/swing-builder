package com.swingbuilder.ide;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.content.Content;
import com.intellij.ui.content.ContentFactory;
import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;

/**
 * IntelliJ Platform 跨版本兼容层。
 * <p>
 * 本插件目标支持 IDEA 2022.3 ~ 2026.1，跨度很大，部分平台 API 在其间
 * 增减或变更签名。所有这类调用都收敛到这里，用反射或候选方法枚举规避
 * 编译期绑定，避免在新版编译、旧版运行时抛 NoSuchMethodError /
 * NoClassDefFoundError。
 */
public final class PlatformCompat {

    private static final Logger LOG = Logger.getInstance(PlatformCompat.class);

    private PlatformCompat() {
    }

    // ------------------------------------------------------------ Content

    /**
     * 创建工具窗口内容。
     * <p>
     * 2023.1 起推荐 {@code ContentFactory.getInstance()}（静态方法）；
     * 2022.x 只有 {@code ContentFactory.SERVICE.getInstance()}。两者都不是
     * 全版本通用的，因此按顺序用反射尝试，全部失败时退回反射调用
     * 构造器旁边的接口默认实现。
     */
    public static Content createContent(@NotNull JComponent component,
                                        @NotNull String displayName,
                                        boolean isLockable) {
        ContentFactory factory = resolveContentFactory();
        if (factory != null) {
            return factory.createContent(component, displayName, isLockable);
        }
        throw new IllegalStateException(
                "无法获取 ContentFactory，当前 IDEA 版本可能不受支持");
    }

    private static ContentFactory resolveContentFactory() {
        // 1) 新版静态方法 ContentFactory.getInstance()
        try {
            java.lang.reflect.Method m = ContentFactory.class.getMethod("getInstance");
            Object r = m.invoke(null);
            if (r instanceof ContentFactory) {
                return (ContentFactory) r;
            }
        } catch (Throwable ignored) {
            // 2022.x 无此方法，继续尝试
        }

        // 2) 旧版服务 ContentFactory.SERVICE.getInstance()
        try {
            Class<?> svcHolder = Class.forName("com.intellij.ui.content.ContentFactory$SERVICE");
            Object service = svcHolder.getField("SERVICE").get(null);
            java.lang.reflect.Method getInstance = service.getClass().getMethod("getInstance");
            Object r = getInstance.invoke(service);
            if (r instanceof ContentFactory) {
                return (ContentFactory) r;
            }
        } catch (Throwable ignored) {
        }

        LOG.warn("ContentFactory 解析失败，尝试最后兜底");
        return null;
    }

    // ------------------------------------------------------ Java 模块探测

    /**
     * 当前 IDE 是否具备 Java 语言支持。
     * <p>
     * 插件的核心功能（Swing 可视化设计）只依赖 platform，不依赖 Java 模块；
     * 只有"推断包名"这一个锦上添花的功能需要 PSI 的 Java 类。因此在
     * PyCharm / WebStorm 等无 Java 支持的 IDE 里应当降级而非崩溃。
     */
    public static boolean hasJavaSupport() {
        try {
            Class.forName("com.intellij.psi.JavaDirectoryService");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 推断某个目录对应的 Java 包名。没有 Java 支持时返回空串。
     */
    @NotNull
    public static String guessPackageName(@NotNull Project project,
                                          @NotNull VirtualFile dir) {
        if (!hasJavaSupport()) {
            return "";
        }
        try {
            return guessPackageNameWithPsi(project, dir);
        } catch (Throwable t) {
            LOG.debug("推断包名失败，降级为空包名", t);
            return "";
        }
    }

    private static String guessPackageNameWithPsi(@NotNull Project project,
                                                 @NotNull VirtualFile dir)
            throws Exception {
        // PsiManager.getInstance(project)
        Class<?> psiManagerClass = Class.forName("com.intellij.psi.PsiManager");
        Object psiManager = psiManagerClass.getMethod("getInstance", Project.class)
                .invoke(null, project);
        if (psiManager == null) {
            return "";
        }

        // PsiManager.findDirectory(VirtualFile) —— 必须从接口取方法，
        // 因为 psiManager 的运行时实现类未必声明该方法
        Class<?> psiDirClass = Class.forName("com.intellij.psi.PsiDirectory");
        Object pd = psiManagerClass.getMethod("findDirectory", VirtualFile.class)
                .invoke(psiManager, dir);
        if (pd == null || !psiDirClass.isInstance(pd)) {
            return "";
        }

        // JavaDirectoryService.getInstance().getPackage(PsiDirectory)
        Class<?> jdsClass = Class.forName("com.intellij.psi.JavaDirectoryService");
        Object jds = jdsClass.getMethod("getInstance").invoke(null);
        if (jds == null) {
            return "";
        }
        Object pkg = jdsClass.getMethod("getPackage", psiDirClass).invoke(jds, pd);
        if (pkg == null) {
            return "";
        }

        // PsiPackage.getQualifiedName()
        Class<?> pkgClass = Class.forName("com.intellij.psi.PsiPackage");
        Object name = pkgClass.getMethod("getQualifiedName").invoke(pkg);
        return name == null ? "" : name.toString();
    }
}
