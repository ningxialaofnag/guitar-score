#!/usr/bin/env bash
# guitar-score 的 GitHub 与 Gitee 自 2026-12-27 起都是同一个「slim 增量快照」镜像：
#   - 每段收尾：bin/repo-close.sh（提交后跑一次；推两端 + 打印提交号/文件数/体积）
#   - 旧入口保留：bin/sync.sh --push → bin/repo-close.sh；bin/sync.sh --status → 只查询
#   - bin/sync.sh 不带参数：只提示，不推送（post-commit 钩子调用时无副作用）
# 详细：docs/GITEE-SLIM-MIRROR.md、docs/REPO-HYGIENE-2026-12-27.md
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2
case "${1:-}" in
  --status) shift; exec ./bin/repo-close.sh --status "$@" ;;
  --push) shift; exec ./bin/repo-close.sh "$@" ;;
  "")
    echo "GitHub/Gitee 的 slim 快照由 bin/repo-close.sh 在每段收尾时统一推送；直接运行它（或 bin/sync.sh --push）即可。" >&2
    exit 0 ;;
  *) echo "用法：bin/repo-close.sh [--status|--push|--only gh|gitee]；兼容入口 bin/sync.sh [--status|--push]" >&2; exit 2 ;;
esac
