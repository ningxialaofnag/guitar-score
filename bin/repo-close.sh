#!/usr/bin/env bash
# guitar-score 每段收尾一键脚本（2026-12-27 起）：
#   提交后运行一次 → 向 GitHub、Gitee 各推一次「同一个 slim 增量快照」，
#   并打印两边的提交号 / 文件数 / 体积。幂等：本地 main 没变就什么都不推。
#
# 平时只做快进 push（链尾追加 1 个快照，不会每次 force）；
# 链长到阈值（默认 12）才自动压回「最近两个快照」并 force-with-lease 一次。
#
#   bin/repo-close.sh                # = --push：收尾推送两端并打印状态
#   bin/repo-close.sh --status       # 只看本地 main / 两端快照 / 体积
#   bin/repo-close.sh --only gitee   # 只推一端（兼容/调试；下一次全量收尾会快进对齐另一端）
#   bin/repo-close.sh --no-measure   # 跳过 Gitee 新克隆体积实测（更快）
#   bin/repo-close.sh --max-chain 2  # 应急：下次推送直接压回 2 快照
#   bin/repo-close.sh --reset-two    # 应急：从最近两个本地 main 重建 2 快照并 force-with-lease 推两端
#
# 详细说明：docs/REPO-HYGIENE-2026-12-27.md、docs/GITEE-SLIM-MIRROR.md
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT" || exit 2

find_python() {
  local c
  for c in "${GUITAR_SCORE_PYTHON:-}" python3 /usr/bin/python3 /opt/homebrew/bin/python3 \
           "$HOME/Documents/musvit-eval/copisteria/.venv/bin/python"; do
    [ -n "$c" ] || continue
    if "$c" -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 9) else 1)' >/dev/null 2>&1; then
      printf '%s' "$c"
      return 0
    fi
  done
  return 1
}

usage() {
  sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'
}

PY="$(find_python)" || {
  echo "repo-close: 找不到可用的 python3（>=3.9）。可设 GUITAR_SCORE_PYTHON=/path/to/python 后重试。" >&2
  exit 1
}

case "${1:-}" in
  -h|--help) usage; exit 0 ;;
  --status) shift; exec "$PY" bin/repo-snapshot-push.py --status "$@" ;;
  --push) shift; exec "$PY" bin/repo-snapshot-push.py --push "$@" ;;
  "") exec "$PY" bin/repo-snapshot-push.py --push ;;
  *) exec "$PY" bin/repo-snapshot-push.py "$@" ;;
esac
