#!/usr/bin/env python3
"""清晰现代印刷谱 30 页验收口径：OSMD 10 页 + GAPS 20 页。

只合并既有产物并调用 compare.py，不重新识别：
- OSMD 10 页（p01–p10）：T-0008 清晰集（`build_printed_corpus.py` 的 clear 集），
  页面在 `<osmd-dir>/clear/`，真值默认 `/tmp/omr-corpus/truth/`，识别结果默认
  `<osmd-dir>/omr-homr-kotlin-exact/`；
- GAPS 20 页（g01–g20）：`gaps_real.py` 的输出（`corpus/manifest.tsv`、`truth/`、`omr/`）。

用法：
  python3 tools/omr-corpus/merge_clear30.py --out /tmp/omr-clear30
输出：`<out>/report/report.md|json`（30 页按 `(小节号, 发声音高)` 多重集严格匹配）。
"""
import argparse
import shutil
import subprocess
import sys
from pathlib import Path


def read_manifest(path: Path):
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines()[1:]:
        if line.strip():
            rows.append(line.split("\t"))
    return rows


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--osmd-dir", type=Path, default=Path("/tmp/osmd-corpus-fixed"))
    parser.add_argument("--osmd-truth", type=Path, default=Path("/tmp/omr-corpus/truth"))
    parser.add_argument("--osmd-omr", type=Path,
                        default=Path("/tmp/osmd-corpus-fixed/omr-homr-kotlin-exact"))
    parser.add_argument("--gaps", type=Path, default=Path("/tmp/omr-gaps-real"))
    parser.add_argument("--out", type=Path, default=Path("/tmp/omr-clear30"))
    args = parser.parse_args()

    out = args.out
    truth_dir, omr_dir = out / "truth", out / "omr"
    for directory in (truth_dir, omr_dir, out / "report"):
        directory.mkdir(parents=True, exist_ok=True)
    manifest = ["page_id\tset\tsource\tpage\tsize"]

    osmd_pages = sorted((args.osmd_dir / "clear").glob("p??.png"))
    if len(osmd_pages) != 10:
        raise SystemExit(f"期望 {args.osmd_dir / 'clear'} 里有 10 页 p01–p10，实际 {len(osmd_pages)}")
    osmd_sizes = {}
    osmd_manifest = args.osmd_dir / "manifest.tsv"
    if osmd_manifest.is_file():
        for row in read_manifest(osmd_manifest):
            if row[1] == "clear":
                osmd_sizes[row[0]] = row[4] if len(row) > 4 else ""
    for page in osmd_pages:
        pid = page.stem
        for src_dir, dst_dir, suffix in (
            (args.osmd_truth, truth_dir, ".tsv"),
            (args.osmd_omr, omr_dir, ".tsv"),
        ):
            src = src_dir / f"{pid}{suffix}"
            if not src.is_file():
                raise SystemExit(f"缺少 {src}")
            shutil.copyfile(src, dst_dir / f"{pid}{suffix}")
        manifest.append(f"{pid}\tclear\tosmd\t{page}\t{osmd_sizes.get(pid, '')}")

    gaps_manifest = args.gaps / "corpus" / "manifest.tsv"
    if not gaps_manifest.is_file():
        raise SystemExit(f"缺少 {gaps_manifest}；先运行 gaps_real.py")
    for row in read_manifest(gaps_manifest):
        pid = row[0]
        if not (pid.startswith("g") and len(pid) == 3):
            continue
        for src_dir, dst_dir in ((args.gaps / "truth", truth_dir), (args.gaps / "omr", omr_dir)):
            src = src_dir / f"{pid}.tsv"
            if not src.is_file():
                raise SystemExit(f"缺少 {src}")
            shutil.copyfile(src, dst_dir / f"{pid}.tsv")
        # 页面路径仍指向 gaps 输出目录，不复制大图。
        manifest.append("\t".join(row))

    (out / "manifest.tsv").write_text("\n".join(manifest) + "\n", encoding="utf-8")
    run = [
        sys.executable, Path(__file__).resolve().parent / "compare.py",
        "--corpus", out, "--truth", truth_dir, "--omr", omr_dir, "--out", out / "report",
    ]
    print("+", " ".join(str(c) for c in run), flush=True)
    subprocess.run([str(c) for c in run], check=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
