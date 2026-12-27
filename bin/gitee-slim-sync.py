#!/usr/bin/env python3
"""LEGACY builder for the Gitee two-snapshot slim repo (superseded 2026-12-27).

Since 2026-12-27 GitHub and Gitee share ONE incremental slim snapshot chain kept by
bin/repo-snapshot-push.py (invoked through bin/repo-close.sh).  This old file is kept
only as a one-off local builder / diagnostic:

  --status  show the old local build + remote refs
  (no args) build the old two-commit slim repo in the local state dir only (no push)
  --push    DEPRECATED: now forwards to `bin/repo-snapshot-push.py --push --only gitee`
            (a fast-forward append on the shared chain; force is used only at the
            chain-length threshold).  It no longer rebuilds/force-pushes a fresh
            two-commit chain, because that would diverge from GitHub's chain.

The old docstring follows for reference.

Local main and GitHub keep the full history. Gitee is a size-bounded backup/mirror:
exactly the newest two local main snapshots, each committed as a synthetic root/child
after omitting bulky historical docs evidence/assets. Nothing is committed or rewritten
in the local repository, and no GitHub ref is touched.
"""
from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
import tarfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
STATE = Path.home() / "Library/Application Support/guitar-score-gitee-mirror"
BUILD = STATE / "build"

# Only Gitee's slim snapshots omit these paths. Local main + GitHub retain them in full.
OMITTED = [
    "docs/redesign/assets",
    "docs/handoff/assets",
    "docs/quality/evidence",
    "docs/recognition-v2.1/evidence",
]
KEEP_VERSIONS = 2


def run(args: list[str], cwd: Path | None = None, env: dict[str, str] | None = None, check: bool = True) -> subprocess.CompletedProcess[str]:
    result = subprocess.run(args, cwd=str(cwd) if cwd else None, env=env, text=True, capture_output=True)
    if check and result.returncode != 0:
        raise RuntimeError(f"command failed ({result.returncode}): {' '.join(args[:4])}...\n{result.stderr[-2000:]}")
    return result


def git_out(args: list[str], cwd: Path = REPO) -> str:
    return run(["git", *args], cwd=cwd).stdout.strip()


def status() -> int:
    print(f"本地完整仓库：{REPO}")
    print("最近两个本地 main 快照（Gitee 会保留的源）：")
    print(git_out(["log", "-2", "--format=%h %ad %s", "--date=short", "main"]))
    print("\nGitee 当前 refs：")
    remote = run(["git", "ls-remote", "--heads", "--tags", "gitee"], cwd=REPO, check=False)
    if remote.returncode != 0:
        print("  （读取失败：" + remote.stderr.strip()[-300:] + "）")
    elif not remote.stdout.strip():
        print("  （空仓库）")
    else:
        print(remote.stdout.rstrip())
    if (BUILD / ".git").is_dir():
        print(f"\n最近一次本地构建：{BUILD}")
        print(git_out(["log", "--format=%h %s", "--reverse"], cwd=BUILD))
        git_dir_bytes = sum(p.stat().st_size for p in (BUILD / ".git").rglob("*") if p.is_file())
        print("构建目录 .git 大小：%.1f MiB" % (git_dir_bytes / 1024 / 1024))
    else:
        print("\n尚无本地 slim 构建；运行 python3 bin/gitee-slim-sync.py 生成。")
    return 0


def clear_worktree() -> None:
    for item in BUILD.iterdir():
        if item.name == ".git":
            continue
        if item.is_symlink() or item.is_file():
            item.unlink()
        else:
            shutil.rmtree(item)


def run_bytes(args: list[str], cwd: Path) -> bytes:
    result = subprocess.run(args, cwd=str(cwd), capture_output=True)
    if result.returncode != 0:
        raise RuntimeError(f"command failed: {' '.join(args[:6])}: {result.stderr.decode(errors='replace')[-1000:]}")
    return result.stdout


def build() -> tuple[list[str], list[str]]:
    sources = git_out(["rev-list", f"--max-count={KEEP_VERSIONS}", "main"]).splitlines()
    if len(sources) != KEEP_VERSIONS or any(len(x) != 40 for x in sources):
        raise RuntimeError(f"本地 main 不足 {KEEP_VERSIONS} 个快照")
    sources.reverse()  # oldest kept snapshot first, newest last (HEAD = latest)
    if BUILD.parent != STATE:
        raise RuntimeError("unexpected build path")
    STATE.mkdir(parents=True, exist_ok=True)
    if BUILD.exists():
        shutil.rmtree(BUILD)
    BUILD.mkdir(parents=True)
    run(["git", "init", "-q", "-b", "main"], cwd=BUILD)
    run(["git", "config", "user.name", "Guitar Score Gitee Mirror"], cwd=BUILD)
    run(["git", "config", "user.email", "gitee-mirror@localhost"], cwd=BUILD)
    run(["git", "config", "commit.gpgsign", "false"], cwd=BUILD)
    # The temporary repo is rebuilt from scratch; background auto-gc would race the final repack.
    run(["git", "config", "gc.auto", "0"], cwd=BUILD)
    run(["git", "config", "maintenance.auto", "false"], cwd=BUILD)
    archive_path = STATE / "snapshot.tar"
    messages = []
    for source in sources:
        subject = git_out(["show", "-s", "--format=%s", source])
        # Clear tracked/untracked worktree without touching .git; then materialize this snapshot.
        clear_worktree()
        archive = run_bytes(["git", "archive", "--format=tar", source, "--", "."] + [f":(exclude){p}" for p in OMITTED], REPO)
        archive_path.write_bytes(archive)
        with tarfile.open(archive_path, "r:") as tf:
            tf.extractall(BUILD, filter="data")
        run(["git", "add", "-A"], cwd=BUILD)
        message = (
            f"mirror: snapshot {source[:8]} ({subject})\n\n"
            f"Gitee slim two-version mirror generated from local main commit {source}.\n"
            f"Omitted only on Gitee slim snapshots: {', '.join(OMITTED)}.\n"
            "Full history and all evidence remain in the local repository and GitHub; "
            "this synthetic commit is not part of local main.\n"
        )
        env = os.environ.copy()
        env.update({
            "GIT_AUTHOR_NAME": "Guitar Score Gitee Mirror",
            "GIT_AUTHOR_EMAIL": "gitee-mirror@localhost",
            "GIT_COMMITTER_NAME": "Guitar Score Gitee Mirror",
            "GIT_COMMITTER_EMAIL": "gitee-mirror@localhost",
        })
        run(["git", "commit", "--allow-empty", "-q", "-m", message], cwd=BUILD, env=env)
        messages.append(git_out(["log", "-1", "--format=%H %s"], cwd=BUILD))
    archive_path.unlink(missing_ok=True)
    count = int(git_out(["rev-list", "--count", "main"], cwd=BUILD))
    if count != KEEP_VERSIONS:
        raise RuntimeError(f"slim repo commit count {count} != {KEEP_VERSIONS}")
    files = len(git_out(["ls-files"], cwd=BUILD).splitlines())
    # Keep the two-commit build compact and make reported size deterministic (no auto-gc race).
    run(["git", "repack", "-adf", "--window=250", "--depth=50", "--quiet"], cwd=BUILD)
    run(["git", "prune-packed"], cwd=BUILD)
    git_dir_bytes = sum(p.stat().st_size for p in (BUILD / ".git").rglob("*") if p.is_file())
    print(f"slim 构建完成：{BUILD}")
    print(f"提交数：{count}；跟踪文件：{files}；.git 压缩后约 {git_dir_bytes / 1024 / 1024:.1f} MiB")
    print("本地 /tmp 构建历史（最旧→最新）：")
    for m in messages:
        print("  " + m)
    print("省略目录（仅 Gitee slim 快照）：" + "、".join(OMITTED))
    return sources, messages


def push() -> int:
    """DEPRECATED (2026-12-27): forward to the shared incremental snapshot tool.

    No longer rebuilds a fresh two-commit chain and force-pushes it (that would
    diverge from GitHub's chain and leave garbage on every run).  The new tool
    appends one fast-forward snapshot and compacts only at the chain threshold.
    """
    tool = Path(__file__).resolve().with_name("repo-snapshot-push.py")
    print("gitee-slim-sync.py --push 已废弃：转发到 repo-snapshot-push.py --push --only gitee"
          "（增量快照链；不再每次 force 重建）")
    return subprocess.call([sys.executable, str(tool), "--push", "--only", "gitee"])


def main() -> int:
    ap = argparse.ArgumentParser(description="guitar-score Gitee two-snapshot slim mirror")
    ap.add_argument("--status", action="store_true", help="show remote refs and recent local/build snapshots")
    ap.add_argument("--push", action="store_true", help="explicitly force-update Gitee main with the two slim snapshots")
    args = ap.parse_args()
    if args.status and args.push:
        ap.error("--status and --push cannot be combined")
    try:
        if args.status:
            return status()
        if args.push:
            return push()
        build()
        return 0
    except Exception as e:
        print(f"gitee-slim-sync failed: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
