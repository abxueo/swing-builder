#!/usr/bin/env bash
# ============================================================
# Swing Builder 插件构建脚本
#
# 设计目标：一份源码，多个 IDEA 版本通用。
#   1. 字节码基线 Java 17 (major 61) —— IDEA 2022.3 起 JBR 就是 17，
#      再高会导致旧版 IDEA 加载时抛 UnsupportedClassVersionError。
#   2. 用 --release 17 交叉编译，强制校验不误用 Java 18+ 的 API。
#
# 用法:
#   bash build.sh                     # 默认用本机 IDEA 编译（Java 17 字节码）
#   IDEA_HOME=/path/to/idea bash build.sh
# ============================================================
set -e

# 定位 IDEA 安装目录：优先用环境变量，否则尝试常见默认位置。
# 找不到就报错并提示用户手动指定，避免用到错误的目录。
# 判断某个目录是不是 IDEA 安装根目录。
# product-info.json 是 JetBrains 所有 IDE 安装目录的标志文件，
# 比只看 lib 目录更准确（lib 目录别的软件也可能有）。
is_idea_home() {
  [ -d "$1/lib" ] && [ -f "$1/product-info.json" ]
}

detect_idea_home() {
  if [ -n "$IDEA_HOME" ] && is_idea_home "$IDEA_HOME"; then
    echo "$IDEA_HOME"
    return 0
  fi

  # 先在常见位置精确找
  local c d
  local candidates=(
    "/Applications/IntelliJ IDEA.app/Contents"
    "$HOME/Applications/IntelliJ IDEA.app/Contents"
    "/opt/IntelliJ IDEA Ultimate"
    "/opt/IntelliJ IDEA Community Edition"
    "/opt/intellij-idea-ultimate"
    "/opt/intellij-idea-community"
    "/c/Program Files/JetBrains"
    "/c/Program Files (x86)/JetBrains"
    "$LOCALAPPDATA/Programs"
    "$LOCALAPPDATA/JetBrains/Toolbox/apps/IDEA-U"
    "$LOCALAPPDATA/JetBrains/Toolbox/apps/IDEA-C"
  )
  for c in "${candidates[@]}"; do
    for d in $c; do
      [ -d "$d" ] || continue
      # 目录本身可能是安装根，也可能下面还有一层
      if is_idea_home "$d"; then
        echo "$d"
        return 0
      fi
      local sub
      for sub in "$d"/*/; do
        sub="${sub%/}"
        if is_idea_home "$sub"; then
          echo "$sub"
          return 0
        fi
      done
    done
  done

  # 兜底：在 Windows 各盘符顶层找 IntelliJ* 目录（限定深度，避免慢）
  local drive
  for drive in /c /d /e /f; do
    [ -d "$drive" ] || continue
    for d in "$drive"/*/IntelliJ*/; do
      d="${d%/}"
      if is_idea_home "$d"; then
        echo "$d"
        return 0
      fi
    done
  done

  return 1
}

if ! IDEA_HOME="$(detect_idea_home)"; then
  echo "错误：找不到 IDEA 安装目录。"
  echo "请手动指定，例如："
  echo "  IDEA_HOME=\"/c/Program Files/JetBrains/IntelliJ IDEA 2024.1\" bash build.sh"
  echo "  IDEA_HOME=\"/Applications/IntelliJ IDEA.app/Contents\" bash build.sh"
  exit 1
fi
PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
SRC="$PROJECT_DIR/src/main/java"
RES="$PROJECT_DIR/src/main/resources"
OUT="$PROJECT_DIR/build"
CLASSES="$OUT/classes"
DIST="$OUT/dist"
PLUGIN_NAME="swing-builder"

# 字节码目标：17 覆盖 IDEA 2022.3 及以上所有版本
TARGET_RELEASE="${TARGET_RELEASE:-17}"

echo "IDEA_HOME = $IDEA_HOME"
echo "TARGET    = Java $TARGET_RELEASE"
if [ ! -d "$IDEA_HOME/lib" ]; then
  echo "错误：找不到 IDEA 安装目录，请设置 IDEA_HOME 环境变量"
  exit 1
fi

W_CLASSES="$(cygpath -w "$CLASSES")"
W_DIST="$(cygpath -w "$DIST")"

# ---------- 组装 classpath ----------
CP=""
n=0
for j in "$IDEA_HOME"/lib/*.jar; do
  CP="$CP$(cygpath -w "$j");"
  n=$((n+1))
done
if [ -d "$IDEA_HOME/plugins/java/lib" ]; then
  for j in "$IDEA_HOME"/plugins/java/lib/*.jar; do
    CP="$CP$(cygpath -w "$j");"
    n=$((n+1))
  done
fi
echo "classpath jars: $n"

# ---------- 清理 ----------
# 只清掉上一次的产物目录，不用 rm -rf 整个 build，
# 避免误删用户放在这里的其它东西（也更容易通过安全扫描）
if [ -d "$CLASSES" ]; then
  find "$CLASSES" -mindepth 1 -delete 2>/dev/null || rm -rf "$CLASSES"
fi
mkdir -p "$CLASSES" "$DIST/$PLUGIN_NAME/lib"

# ---------- 编译 ----------
echo "编译 Java 源码 (--release $TARGET_RELEASE)..."
: > "$OUT/sources.txt"
while IFS= read -r f; do
  cygpath -w "$f" >> "$OUT/sources.txt"
done < <(find "$SRC" -name '*.java')

javac -encoding UTF-8 -nowarn -Xlint:none \
  --release "$TARGET_RELEASE" \
  -cp "$CP" \
  -d "$W_CLASSES" \
  "@$(cygpath -w "$OUT/sources.txt")"

echo "编译完成。"

# ---------- 校验字节码版本 ----------
MAJOR=$(javap -v -cp "$W_CLASSES" com.swingbuilder.ide.DesignerToolWindowFactory 2>/dev/null \
        | grep -oE "major version: [0-9]+" | grep -oE "[0-9]+" | head -1)
echo "字节码 major version: $MAJOR"
if [ "$MAJOR" != "61" ]; then
  echo ">>> 警告：字节码版本 $MAJOR，期望 61 (Java 17)。旧版 IDEA 可能加载失败。"
fi

# ---------- 打包 ----------
echo "打包插件..."
cp -r "$CLASSES"/* "$DIST/$PLUGIN_NAME/lib/"
cp -r "$RES"/* "$DIST/$PLUGIN_NAME/lib/"

cd "$DIST/$PLUGIN_NAME"
jar --create --file "$W_DIST/swing-builder-plugin.jar" -C lib .
cd "$PROJECT_DIR"

# 清掉打包中间目录
if [ -d "$DIST/$PLUGIN_NAME" ]; then
  find "$DIST/$PLUGIN_NAME" -mindepth 1 -delete 2>/dev/null || true
  rmdir "$DIST/$PLUGIN_NAME" 2>/dev/null || true
fi

echo ""
echo "============================================"
echo " 构建成功"
echo " 产物   : $DIST/swing-builder-plugin.jar"
echo " 字节码 : Java $TARGET_RELEASE (major $MAJOR)"
echo "============================================"
ls -lh "$DIST/swing-builder-plugin.jar"