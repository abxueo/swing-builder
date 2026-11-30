# Swing Builder

一个 IntelliJ IDEA 的 Swing 界面可视化设计器插件。拖控件到画布，松手即生成 Java 源码。

> 目标是把 JFormDesigner 那类工具的核心体验搬进 IDEA，并且**不产生附属文件** —— 设计数据以注释形式存在 `.java` 里，可以直接提交 Git。

---

## 功能

### 可视化设计

| 能力 | 说明 |
|---|---|
| 自定义拖拽 | 不用 `TransferHandler`，自绘半透明幽灵窗跟随光标，落点按像素计算 |
| null 绝对布局 | 真 `setLayout(null)` + `setBounds`，支持拖动、8 向手柄缩放 |
| 真实布局预览 | 7 种布局（null / Border / Flow / Grid / Card / Box / GridBag）按真实 LayoutManager 计算位置，所见即运行所得 |
| 38 种控件 | 基础 / 文本 / 选择 / 数据展示 / 容器 / 菜单 / 窗口 |
| 嵌套容器 | 面板内可再放面板，坐标自动换算，命中测试取最深层 |
| 网格吸附 | 8px 网格 + 坐标刻度 + 兄弟控件边界对齐辅助线 |

### 代码生成

- 拖拽 450ms 防抖后自动写回源码
- 新建窗体生成可直接 `Run` 的完整框架（`main` + 构造 + `initComponents`）
- 三个受控区段：自动区、事件区、设计数据区，互不干扰

### 事件

- 按控件类型列出可用监听器（按钮点击、文本改变、选中项改变…）
- 键盘事件支持绑定单个或多个按键，直接在对话框里按键捕获
- 删除控件时清理其事件方法，写过真实代码的会确认

### AI 辅助（可选）

- 用自然语言生成事件方法实现
- `@控件名` 引用其他控件，支持一次插入多个，实现联动
- 可选择代码写进单个方法，或**分发到各控件自己的方法**
- 生成后自动做语法检查，发现问题可让 AI 修复
- 独立的「AI 检测」按钮，检查全文件的完整性、结构、隐患

> **AI 功能默认关闭，需要自行配置接口。** 本项目不预置任何服务商地址或模型名，见下文。

---

## 安装

### 从源码构建

要求：JDK 17+、本机已安装 IntelliJ IDEA。

```bash
git clone https://github.com/abxueo/swing-builder.git
cd swing-builder

# 自动探测本机 IDEA 安装位置
bash build.sh

# 或手动指定
IDEA_HOME="/c/Program Files/JetBrains/IntelliJ IDEA 2024.1" bash build.sh
IDEA_HOME="/Applications/IntelliJ IDEA.app/Contents" bash build.sh

# Linux/macOS 也可以直接用 Gradle
./gradlew buildPlugin
```

产物在 `build/dist/swing-builder-plugin.jar`。

### 装进 IDEA

`Settings` → `Plugins` → 齿轮 → **Install Plugin from Disk** → 选上面的 jar → 重启。

支持 IDEA 2022.3 及以上（字节码基线 Java 17），Ultimate 与 Community 均可。

---

## 快速上手

1. 右键任意目录 → `New` → **Swing 窗体** → 填类名 → OK
   生成的 `.java` 直接可以 Run
2. 右侧边栏点 **Swing Builder** 打开设计器
3. 从左侧控件面板拖到画布
4. 选中控件，在右侧属性面板调位置尺寸
5. 停手约半秒，代码自动写回文件

选中根容器（`mainPanel`）改宽高 = 改整个窗体大小。

---

## 配置 AI（可选）

插件不自带模型服务。任何 **OpenAI 兼容**的接口都能用。

`Settings` → `Tools` → **Swing Builder AI**：

| 项 | 说明 |
|---|---|
| 接口地址 | 你的服务 Base URL，通常以 `/v1` 结尾，**不要**带 `/chat/completions` |
| 模型名称 | 该服务商支持的模型名 |
| API Key | 你的密钥 |

填完点「测试连接」验证。Key 只保存在本机 IDEA 配置目录（`swingBuilderAi.xml`），不会上传。

可以用的服务包括但不限于：OpenAI、DeepSeek、通义千问、智谱、Moonshot、本地 Ollama / LM Studio 等，只要兼容 OpenAI 的 `/chat/completions` 协议即可。

---

## 代码结构

```
src/main/java/com/swingbuilder/
├── model/        数据模型（窗体、控件、事件、布局、序列化）
├── codegen/      代码生成与源码区段替换
├── designer/     画布、拖拽、属性面板、右键菜单
├── ide/          IDEA 集成（工具窗口、Action、对话框）
└── ai/           AI 能力（客户端、提示词、代码定位、检测）
```

几个关键实现点：

- **零外部依赖**：JSON 解析自带（`Json.java`），HTTP 用 JDK 17 的 `java.net.http`。不引 Gson / Jackson / OkHttp，避免与 IDEA 自带库版本冲突。
- **语法检查用 PSI**：`SyntaxChecker` 走 IDEA 自己的 Java 解析器，结果与编辑器红波浪线一致。
- **只替换方法体**：`MethodLocator` 按花括号配平定界，跳过字符串 / 字符字面量 / 注释，不会碰其它方法。

---

## 三个受控区段

生成的代码里有两类标记，**自动生成区不要手改**：

```java
// ==== Swing Builder: BEGIN (auto-generated, do not edit) ====
//   字段、访问器、initComponents、构造函数、事件注册
// ==== Swing Builder: END ====

// ==== Swing Builder: EVENTS BEGIN (yours, safe from regeneration) ====
//   你的业务代码，只补不改
// ==== Swing Builder: EVENTS END ====

// ==== Swing Builder: MODEL BEGIN ====
//   设计数据快照（Base64）
// ==== Swing Builder: MODEL END ====
```

---

## 已知限制

- 只支持 Swing，不支持 JavaFX / SWT
- 非 null 布局的容器内不能拖动控件（布局管理器会覆盖坐标），需要改布局参数
- AI 生成结果依赖所选模型能力，可能误报或漏报，不能替代编译器
- AI 检测要把整个文件发给模型，文件越大越慢、消耗越多

---

## 更新记录

每次版本变动的详细说明都记录在 [CHANGELOG.md](CHANGELOG.md)，
GitHub 的 [Releases](../../releases) 页面同步对应的版本说明。

当前版本：**1.3.10**

## 贡献

欢迎提 Issue 和 PR。

- 提交前请跑一遍 `bash verify/run.sh`（如果仓库里带了验证脚本）
- 新增控件请同步更新控件清单与测试
- 不要提交任何真实 API Key

---

## 许可

[MIT](LICENSE)

---

## 免责声明

本工具生成的代码请自行审查后使用。AI 功能会把你选择的源码内容发送到你配置的第三方接口，请自行确认该接口的数据处理政策。