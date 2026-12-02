plugins {
    id("java")
    id("org.jetbrains.intellij") version "1.17.4"
}

group = "com.swingbuilder"
version = "1.3.13"

repositories {
    mavenCentral()
    maven("https://cache-redirector.jetbrains.com/intellij-dependencies")
}

dependencies {
    // IntelliJ Platform 版本：与本机 IDEA 2025.3.6 对齐
    intellij {
        version.set("2025.3")
        type.set("IU")
        plugins.set(listOf("com.intellij.java"))
    }
}

java {
    // 字节码基线 17：覆盖 IDEA 2022.3+ (该版本起 JBR 为 17)
    // 不要提到 21，否则 2022.3 ~ 2024.1 的 IDEA 会抛 UnsupportedClassVersionError
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks {
    withType<JavaCompile> {
        options.encoding = "UTF-8"
        // 用 --release 交叉编译，强制校验不误用 Java 18+ API
        options.release.set(17)
    }

    patchPluginXml {
        // 2022.3 起支持；不设上限，后续版本可继续使用
        sinceBuild.set("223")
    }

    buildSearchableOptions {
        enabled = false
    }

    // 直接把 zip 产物放到 dist/ 下，便于安装
    buildPlugin {
        archiveFileName.set("swing-builder-${version}.zip")
    }
}