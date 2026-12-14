#!/usr/bin/env bash
# 找到可用的 JDK（17+），把它的 home 打印到 stdout；找不到返回 1。
# 供 _ci/kmp-target-check.sh 与 _ci/g0.sh 共用：本机 java 可能根本不在 PATH 上，
# 所以按 JAVA_HOME → PATH → 常见安装目录的顺序找，并要求大版本 >= 17。
set -uo pipefail

java_major() {
  "$1/bin/java" -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+)[^"]*".*/\1/'
}

for candidate in \
  "${JAVA_HOME:-}" \
  "$(dirname "$(dirname "$(command -v java 2>/dev/null || true)")" 2>/dev/null || true)" \
  "$HOME"/tools/jdk*/Contents/Home \
  "$HOME"/tools/jdk-*/Contents/Home \
  /Library/Java/JavaVirtualMachines/*/Contents/Home \
  "$HOME"/Library/Java/JavaVirtualMachines/*/Contents/Home \
  /opt/homebrew/opt/openjdk*/libexec/openjdk.jdk/Contents/Home \
  /usr/local/opt/openjdk*/libexec/openjdk.jdk/Contents/Home \
  "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
  [ -n "$candidate" ] && [ -x "$candidate/bin/java" ] || continue
  major=$(java_major "$candidate")
  if [ -n "$major" ] && [ "$major" -ge 17 ] 2>/dev/null; then
    echo "$candidate"
    exit 0
  fi
done

exit 1
