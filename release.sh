#!/usr/bin/env bash
# ============================================================
# 发布脚本：把当前改动推送到 GitHub，并同步文字版更新说明
#
# 用法：
#   bash release.sh                      # 只推送代码与 CHANGELOG
#   bash release.sh 1.3.7 "修复 xxx"      # 同时升版本、打 tag、发 Release
#
# 它做四件事：
#   1. 从 CHANGELOG.md 抽出指定版本的说明文字
#   2. 生成 build/release-notes.md（可直接粘到 GitHub Release）
#   3. 打 tag 并推送
#   4. 有 gh CLI 时自动创建 Release，没有则打印手动步骤
# ============================================================
set -u

cd "$(dirname "$0")"
ROOT="$(pwd)"
VERSION="${1:-}"
TITLE="${2:-}"

# ---------- 工具
need() {
  command -v "$1" >/dev/null 2>&1
}

# 从 CHANGELOG 里取某个版本的段落
extract_notes() {
  local ver="$1"
  [ -f CHANGELOG.md ] || return 1
  # 从 "## [ver]" 开始，到下一个 "## [" 之前
  awk -v v="## [$ver]" '
    index($0, v) == 1 { found=1; next }
    found && /^## \[/ { exit }
    found { print }
  ' CHANGELOG.md
}

# ---------- 先检查待提交内容
if [ -n "$(git status --porcelain)" ]; then
  echo "检测到未提交的改动，先提交："
  git status --short
  echo ""
  echo "请先 git add -A && git commit，或告诉我按什么信息提交"
  exit 1
fi

# ---------- 没给版本号：只推送 + 提示
if [ -z "$VERSION" ]; then
  echo "== 推送代码 =="
  git push || exit 1
  echo ""
  echo "已推送。当前 HEAD: $(git rev-parse --short HEAD)"
  echo ""
  echo "如需发布版本，请执行："
  echo "  bash release.sh <版本号> \"<一句话标题>\""
  exit 0
fi

# ---------- 检查版本号是否已在 CHANGELOG
NOTES="$(extract_notes "$VERSION")"
if [ -z "$NOTES" ]; then
  echo "错误：CHANGELOG.md 里找不到 [${VERSION}] 的段落。"
  echo "请先在 CHANGELOG.md 里加上这个版本的说明，再执行本脚本。"
  exit 1
fi

# ---------- 检查 tag 是否已存在
if git rev-parse "v${VERSION}" >/dev/null 2>&1; then
  echo "错误：tag v${VERSION} 已存在。"
  exit 1
fi

# ---------- 同步版本号到构建文件
echo "== 同步版本号到 ${VERSION} =="
if [ -f build.gradle.kts ]; then
  sed -i.bak "s/^version = \".*\"/version = \"${VERSION}\"/" build.gradle.kts \
    && rm -f build.gradle.kts.bak
  echo "   build.gradle.kts"
fi
if [ -f src/main/resources/META-INF/plugin.xml ]; then
  sed -i.bak "s|<version>.*</version>|<version>${VERSION}</version>|" \
    src/main/resources/META-INF/plugin.xml && rm -f src/main/resources/META-INF/plugin.xml.bak
  echo "   plugin.xml"
fi

if [ -n "$(git status --porcelain)" ]; then
  git add -A
  git commit -q -m "chore: bump version to ${VERSION}"
  echo "   已提交版本号变更"
fi

# ---------- 生成 Release 说明文件
mkdir -p build
NOTES_FILE="build/release-notes.md"
{
  if [ -n "$TITLE" ]; then
    echo "# ${TITLE}"
    echo ""
  fi
  # 保留空行：Markdown 的段落和表格依赖空行分隔，
  # 之前把它们删掉会导致渲染错乱
  printf '%s\n' "$NOTES" | head -200
} > "$NOTES_FILE"
echo "== Release 说明已生成: ${NOTES_FILE} =="

# ---------- 打 tag 并推送
echo "== 打 tag 并推送 =="
git tag -a "v${VERSION}" -m "Swing Builder ${VERSION}"
git push origin HEAD || exit 1
git push origin "v${VERSION}" || exit 1

# ---------- 有 gh 就自动建 Release
if need gh; then
  echo "== 创建 GitHub Release =="
  gh release create "v${VERSION}" \
    --title "${TITLE:-v${VERSION}}" \
    --notes-file "$NOTES_FILE" || {
      echo "自动创建失败，请手动到 Releases 页面粘贴 ${NOTES_FILE} 的内容"
    }
else
  echo ""
  echo "未检测到 gh CLI，请手动创建 Release："
  echo "  1. 打开 https://github.com/abxueo/swing-builder/releases/new"
  echo "  2. Tag 选 v${VERSION}"
  echo "  3. 标题填 ${TITLE:-v${VERSION}}"
  echo "  4. 说明粘贴 ${NOTES_FILE} 的内容"
fi

echo ""
echo "完成。版本 ${VERSION} 已推送。"