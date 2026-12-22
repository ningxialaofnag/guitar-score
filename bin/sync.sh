#!/usr/bin/env bash
# guitar-score 的 Gitee 现在只保留最近两个精简快照，不再是完整历史镜像。
# 本地 main + GitHub 仍是完整历史；不要恢复“每次提交自动 force 推 Gitee”。
#
#   bin/sync.sh            不自动推送，只提示（post-commit 钩子调用时无副作用）
#   bin/sync.sh --status   看 Gitee refs 与最近本地/构建快照
#   bin/sync.sh --push     显式构建并 force 更新 Gitee main（只有最近两个精简版本）
#
# 详细说明：docs/GITEE-SLIM-MIRROR.md（本地操作手册 ~/Documents/看谱软件-Gitee同步说明.md 第九节）
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2
case "${1:-}" in
  --status) exec python3 bin/gitee-slim-sync.py --status ;;
  --push) exec python3 bin/gitee-slim-sync.py --push ;;
  "")
    echo "Gitee 为两版本精简镜像，不再每次提交自动推送；需要更新时显式执行 bin/sync.sh --push。" >&2
    exit 0 ;;
  *) echo "用法：bin/sync.sh [--status|--push]" >&2; exit 2 ;;
esac
