#!/usr/bin/env python3
"""T-0008 P4：真实曲谱 PDF 全量扫描（外部 homr 引擎）。

用途：对用户提供的真实吉他曲谱 PDF（~/Downloads/曲谱）逐页渲染 → homr 识别 → 逐页质量
统计，用来回答「这套识别链在真实出版谱/扫描谱上能否跑通、坏在哪」。本脚本只组织外部
进程和统计，不拷贝 homr 代码；依赖 `~/.cache/homr-venv` 里的 homr 与 pypdfium2。

每个 PDF 按 SHA-256 去重；渲染用 pypdfium2（灰度，300 dpi，宽度上限 2500 px；homr 内部
会再缩到 1920 宽），以 8 页一批交给 homr 的目录模式（同一进程复用 ONNX 会话）。逐页输出：
  <out>/pages/<doc_id>/p0001.musicxml   homr 原始 MusicXML
  <out>/pages/<doc_id>/p0001.json       该页统计（状态、小节、音符、调号/拍号/谱号、批次耗时）
  <out>/teasers/<doc_id>/p0001.jpg      缩小后的识别叠加图，供抽检
  <out>/logs/<doc_id>/batch-*.log       homr 原始日志
  <out>/pages.tsv, summary.json, summary.md

状态：ok / no_staff（识别不到谱表，多半是封面、目录、空白页或纯 TAB）/ error / timeout。
断点续跑：已有且 status=ok 的页跳过；`--retry-failed` 重跑失败页。
"""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

try:
    import pypdfium2 as pdfium  # type: ignore
    from PIL import Image  # type: ignore
except Exception as exc:  # pragma: no cover - 环境错误提示
    print(f"需要 homr venv 的 pypdfium2/Pillow（{exc}）；请用 ~/.cache/homr-venv/bin/python 运行", file=sys.stderr)
    raise

DEFAULT_HOMR = os.path.expanduser("~/.cache/homr-venv/bin/homr")


@dataclass
class PdfInfo:
    doc_id: str
    path: Path
    sha256: str
    pages: int
    aliases: list[str]


def sha256_of(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def discover(pdf_dir: Path) -> list[PdfInfo]:
    files = sorted(
        [p for p in pdf_dir.iterdir() if p.is_file() and p.suffix.lower() == ".pdf"],
        key=lambda p: p.name,
    )
    by_hash: dict[str, list[Path]] = {}
    order: list[str] = []
    for f in files:
        digest = sha256_of(f)
        if digest not in by_hash:
            by_hash[digest] = []
            order.append(digest)
        by_hash[digest].append(f)
    result = []
    for i, digest in enumerate(order):
        paths = by_hash[digest]
        doc = pdfium.PdfDocument(str(paths[0]))
        try:
            n = len(doc)
        finally:
            doc.close()
        result.append(
            PdfInfo(
                doc_id=f"doc{i:02d}",
                path=paths[0],
                sha256=digest,
                pages=n,
                aliases=[p.name for p in paths[1:]],
            )
        )
    return result


def count_systems(xml_text: str, measures: int) -> int:
    # homr 在每个新系统第一小节前写 <print new-system="yes" />
    return 1 + xml_text.count('new-system="yes"') if measures else 0


def read_musicxml(path: Path) -> dict:
    raw = path.read_text(encoding="utf-8", errors="replace")
    root = ET.fromstring(raw)
    parts = root.findall("part")
    measures = 0
    notes = 0
    rests = 0
    chords = 0
    grace = 0
    beams = 0
    ties = 0
    slurs = 0
    tuplets = 0
    voices: set[str] = set()
    keys: list[str] = []
    times: list[str] = []
    clefs: list[str] = []
    imgpos = 0
    for part in parts:
        for m in part.findall("measure"):
            measures += 1
            for n in m.findall("note"):
                if n.find("rest") is not None:
                    rests += 1
                else:
                    notes += 1
                if n.find("chord") is not None:
                    chords += 1
                if n.find("grace") is not None:
                    grace += 1
                if n.find("beam") is not None:
                    beams += 1
                if n.find("tie") is not None:
                    ties += 1
                if n.find("notations/slur") is not None:
                    slurs += 1
                if n.find("time-modification") is not None:
                    tuplets += 1
                v = n.findtext("voice")
                if v:
                    voices.add(v)
        for attr in part.iter("attributes"):
            k = attr.find("key/fifths")
            if k is not None and k.text not in keys:
                keys.append(k.text)
            st = attr.find("time")
            if st is not None:
                beats = st.findtext("beats") or "?"
                beat_type = st.findtext("beat-type") or "?"
                rule = st.find("senza-misura") is not None
                label = "senza-misura" if rule else f"{beats}/{beat_type}"
                if label not in times:
                    times.append(label)
            c = attr.find("clef")
            if c is not None:
                sign = c.findtext("sign") or "?"
                line = c.findtext("line") or "?"
                octv = c.findtext("clef-octave-change")
                label = f"{sign}{line}" + (f"({octv})" if octv else "")
                if label not in clefs:
                    clefs.append(label)
    # homr 给每个音符写 <!-- imgpos: x, y -->；统计带原图坐标的音符数
    imgpos = raw.count("imgpos:")
    return {
        "parts": len(parts),
        "measures": measures,
        "systems": count_systems(raw, measures),
        "notes": notes,
        "rests": rests,
        "chords": chords,
        "grace": grace,
        "beams": beams,
        "ties": ties,
        "slurs": slurs,
        "tuplets": tuplets,
        "voices": len(voices),
        "imgpos_notes": imgpos,
        "keys": "|".join(keys),
        "times": "|".join(times),
        "clefs": "|".join(clefs),
        "xml_bytes": len(raw),
    }


def render_pages(pdf_path: Path, pages: list[int], out_dir: Path, dpi: int, max_width: int) -> None:
    doc = pdfium.PdfDocument(str(pdf_path))
    try:
        for pno in pages:
            page = doc[pno - 1]
            try:
                w, _h = page.get_size()
                scale = dpi / 72.0
                if w * scale > max_width:
                    scale = max_width / w
                im = page.render(scale=scale).to_pil().convert("L")
                im.save(out_dir / f"p{pno:04d}.png")
            finally:
                page.close()
    finally:
        doc.close()


def process_batch(job: dict) -> list[dict]:
    """一个批次：渲染 → 调一次 homr（目录模式）→ 解析每页结果。在子进程里跑。"""
    pdf_path = Path(job["pdf_path"])
    pages = job["pages"]
    doc_id = job["doc_id"]
    out = Path(job["out"])
    started = time.monotonic()
    tmp_root = out / "tmp"
    tmp_root.mkdir(parents=True, exist_ok=True)
    tmp_dir = Path(tempfile.mkdtemp(prefix=f"{doc_id}-", dir=tmp_root))
    logs_dir = out / "logs" / doc_id
    logs_dir.mkdir(parents=True, exist_ok=True)
    tag = f"batch-{pages[0]:04d}-{pages[-1]:04d}"
    log_path = logs_dir / f"{tag}.log"
    errors: dict[int, str] = {}
    timeout = False
    rc = None
    log_text = ""
    try:
        render_pages(pdf_path, pages, tmp_dir, job["dpi"], job["max_width"])
        cmd = [job["homr_bin"], "--gpu", "no", "--no-title", str(tmp_dir)]
        try:
            proc = subprocess.run(
                cmd, capture_output=True, text=True, timeout=job["timeout_sec"], cwd=str(tmp_dir)
            )
            rc = proc.returncode
            log_text = proc.stdout + "\n" + proc.stderr
        except subprocess.TimeoutExpired as exc:
            timeout = True
            rc = -1
            log_text = ((exc.stdout or b"").decode("utf-8", "replace") if isinstance(exc.stdout, bytes) else exc.stdout or "") + "\n" + (
                (exc.stderr or b"").decode("utf-8", "replace") if isinstance(exc.stderr, bytes) else exc.stderr or ""
            )
            log_text += f"\n[real_sweep] timeout after {job['timeout_sec']}s\n"
        log_path.write_text(log_text, encoding="utf-8")

        # homr 目录模式在单页异常时继续；错误行形如：
        # An error occurred while processing /tmp/.../p0001.png: No staffs found
        for line in log_text.splitlines():
            m = re.search(r"An error occurred while processing (.*?): (.*)", line)
            if not m:
                continue
            img_name = Path(m.group(1)).name
            mp = re.match(r"p(\d+)\.png$", img_name)
            if mp:
                errors[int(mp.group(1))] = m.group(2).strip()

        batch_elapsed_ms = int((time.monotonic() - started) * 1000)
        pages_dir = out / "pages" / doc_id
        pages_dir.mkdir(parents=True, exist_ok=True)
        teaser_dir = out / "teasers" / doc_id
        teaser_dir.mkdir(parents=True, exist_ok=True)
        records = []
        for pno in pages:
            rid = f"p{pno:04d}"
            xml_src = tmp_dir / f"{rid}.musicxml"
            rec: dict = {
                "doc_id": doc_id,
                "pdf": pdf_path.name,
                "page": pno,
                "id": rid,
                "render_width": None,
                "batch_pages": len(pages),
                "batch_ms": batch_elapsed_ms,
            }
            if xml_src.is_file() and xml_src.stat().st_size > 0:
                shutil.copy2(xml_src, pages_dir / f"{rid}.musicxml")
                try:
                    metrics = read_musicxml(pages_dir / f"{rid}.musicxml")
                    rec.update(metrics)
                    rec["status"] = "ok"
                except Exception as exc:  # XML 解析失败也记下来，不中断扫描
                    rec["status"] = "error"
                    rec["error"] = f"musicxml parse failed: {type(exc).__name__}: {exc}"
            else:
                msg = errors.get(pno)
                if timeout:
                    rec["status"] = "timeout"
                    rec["error"] = f"batch timeout after {job['timeout_sec']}s"
                elif msg and ("staff" in msg.lower() or "no noteheads" in msg.lower()):
                    rec["status"] = "no_staff"
                    rec["error"] = msg
                else:
                    rec["status"] = "error"
                    rec["error"] = msg or f"homr produced no MusicXML (batch rc={rc})"
            teaser_src = tmp_dir / f"{rid}_teaser.png"
            if teaser_src.is_file():
                try:
                    im = Image.open(teaser_src).convert("RGB")
                    if im.width > 1000:
                        im = im.resize((1000, round(im.height * 1000 / im.width)))
                    im.save(teaser_dir / f"{rid}.jpg", quality=82)
                except Exception:
                    pass
            (pages_dir / f"{rid}.json").write_text(
                json.dumps(rec, ensure_ascii=False, indent=2), encoding="utf-8"
            )
            records.append(rec)
        return records
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)


def batch_job(pdf: PdfInfo, pages: list[int], args, homr_bin: str) -> dict:
    return {
        "doc_id": pdf.doc_id,
        "pdf_path": str(pdf.path),
        "pages": pages,
        "out": str(Path(args.out).resolve()),
        "homr_bin": homr_bin,
        "dpi": args.dpi,
        "max_width": args.max_width,
        "timeout_sec": args.timeout_sec,
    }


def read_page_records(out: Path, doc_id: str, pages: list[int]) -> dict[int, dict]:
    res = {}
    for pno in pages:
        f = out / "pages" / doc_id / f"p{pno:04d}.json"
        if f.is_file():
            try:
                rec = json.loads(f.read_text(encoding="utf-8"))
                # Early batches classified "No noteheads or clefs found" as error; it means
                # empty/front-matter pages just like "No staffs found". Normalize on read so
                # reports and future runs treat it as no_staff (no need to rerun those pages).
                if rec.get("status") == "error":
                    msg = str(rec.get("error", "")).lower()
                    if "no staffs" in msg or "no noteheads" in msg:
                        rec["status"] = "no_staff"
                res[pno] = rec
            except Exception:
                pass
    return res


def write_reports(out: Path, infos: list[PdfInfo], config: dict) -> None:
    rows = []
    agg = {
        "pdfs": 0,
        "pages": 0,
        "ok": 0,
        "no_staff": 0,
        "error": 0,
        "timeout": 0,
        "notes": 0,
        "measures": 0,
        "systems": 0,
        "rests": 0,
        "chords": 0,
        "duration_ms": 0,
    }
    for pdf in infos:
        recs = read_page_records(out, pdf.doc_id, list(range(1, pdf.pages + 1)))
        stats = {"doc_id": pdf.doc_id, "pdf": pdf.path.name, "pages": pdf.pages, "aliases": pdf.aliases}
        for st in ("ok", "no_staff", "error", "timeout"):
            stats[st] = sum(1 for r in recs.values() if r.get("status") == st)
        stats["missing"] = pdf.pages - len(recs)
        stats["notes"] = sum(r.get("notes", 0) for r in recs.values() if r.get("status") == "ok")
        stats["measures"] = sum(r.get("measures", 0) for r in recs.values() if r.get("status") == "ok")
        stats["systems"] = sum(r.get("systems", 0) for r in recs.values() if r.get("status") == "ok")
        stats["rests"] = sum(r.get("rests", 0) for r in recs.values() if r.get("status") == "ok")
        stats["chords"] = sum(r.get("chords", 0) for r in recs.values() if r.get("status") == "ok")
        # 批次耗时按页分摊，仅作吞吐量估计
        stats["duration_ms"] = sum(
            (r.get("batch_ms", 0) / max(1, r.get("batch_pages", 1))) for r in recs.values()
        )
        stats["ok_rate"] = stats["ok"] / pdf.pages if pdf.pages else 0.0
        rows.append(stats)
        agg["pdfs"] += 1
        agg["pages"] += pdf.pages
        for st in ("ok", "no_staff", "error", "timeout"):
            agg[st] += stats[st]
        for k in ("notes", "measures", "systems", "rests", "chords"):
            agg[k] += stats[k]
        agg["duration_ms"] += stats["duration_ms"]

    summary = {"config": config, "totals": agg, "pdfs": rows}
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = []
    lines.append("# 真实曲谱 PDF 扫描统计（homr，自动指标，不含人工真值）\n")
    lines.append(f"- 生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}")
    lines.append(
        f"- 配置：dpi={config['dpi']}, max_width={config['max_width']}, "
        f"batch_pages={config['batch_pages']}, homr={config['homr_bin']}"
    )
    lines.append(
        f"- 合计：{agg['pdfs']} 份去重 PDF / {agg['pages']} 页；"
        f"ok={agg['ok']}（{agg['ok'] / max(1, agg['pages']):.1%}），"
        f"no_staff={agg['no_staff']}，error={agg['error']}，timeout={agg['timeout']}，未跑={agg['pages'] - agg['ok'] - agg['no_staff'] - agg['error'] - agg['timeout']}"
    )
    lines.append(
        f"- 识别出：{agg['notes']} 音符 / {agg['measures']} 小节 / {agg['systems']} 系统 / {agg['rests']} 休止 / {agg['chords']} 和弦音；"
        f"平均 {agg['notes'] / max(1, agg['measures']):.1f} 音/小节"
    )
    processed = agg["ok"] + agg["no_staff"] + agg["error"] + agg["timeout"]
    lines.append(f"- 吞吐（按批次均摊）：约 {agg['duration_ms'] / max(1, processed) / 1000:.1f} s/页（本机）\n")
    lines.append("| # | PDF | 页数 | ok | no_staff | error | timeout | 音符 | 小节 | 系统 | 音/小节 |")
    lines.append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
    for s in rows:
        lines.append(
            f"| {s['doc_id']} | {s['pdf']} | {s['pages']} | {s['ok']} | {s['no_staff']} | "
            f"{s['error']} | {s['timeout']} | {s['notes']} | {s['measures']} | {s['systems']} | "
            f"{s['notes'] / max(1, s['measures']):.1f} |"
        )
    (out / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    # 每页明细 TSV
    cols = [
        "doc_id", "pdf", "page", "id", "status", "error", "parts", "measures", "systems", "notes",
        "rests", "chords", "grace", "voices", "keys", "times", "clefs", "imgpos_notes", "batch_ms",
    ]
    with (out / "pages.tsv").open("w", encoding="utf-8") as f:
        f.write("\t".join(cols) + "\n")
        for pdf in infos:
            for pno in range(1, pdf.pages + 1):
                r = read_page_records(out, pdf.doc_id, [pno]).get(pno)
                if not r:
                    continue
                f.write("\t".join(str(r.get(c, "")).replace("\t", " ") for c in cols) + "\n")
    print(f"summary: {out / 'summary.md'}")


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--pdf-dir", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--homr-bin", default=os.environ.get("HOMR_BIN", DEFAULT_HOMR))
    ap.add_argument("--jobs", type=int, default=3)
    ap.add_argument("--dpi", type=int, default=300)
    ap.add_argument("--max-width", type=int, default=2500)
    ap.add_argument("--batch-pages", type=int, default=8)
    ap.add_argument("--timeout-sec", type=int, default=900)
    ap.add_argument("--only", action="append", default=[], help="只处理文件名包含该子串的 PDF（可多次）")
    ap.add_argument("--max-pages-per-pdf", type=int, default=0, help="只跑每个 PDF 的前 N 页（0=全部）")
    ap.add_argument("--start-page", type=int, default=1)
    ap.add_argument("--retry-failed", action="store_true", help="重跑非 ok 的页")
    ap.add_argument("--report-only", action="store_true", help="只根据已有结果重写报告，不跑识别")
    args = ap.parse_args()

    pdf_dir = Path(args.pdf_dir).expanduser().resolve()
    out = Path(args.out).expanduser().resolve()
    out.mkdir(parents=True, exist_ok=True)
    homr_bin = str(Path(args.homr_bin).expanduser())
    if not Path(homr_bin).is_file():
        print(f"homr 不存在：{homr_bin}", file=sys.stderr)
        sys.exit(2)
    infos = discover(pdf_dir)
    if args.only:
        infos = [i for i in infos if any(o.lower() in i.path.name.lower() for o in args.only)]
    if not infos:
        print("没有匹配的 PDF", file=sys.stderr)
        sys.exit(2)

    selected: dict[str, list[int]] = {}
    for pdf in infos:
        last = pdf.pages if args.max_pages_per_pdf <= 0 else min(pdf.pages, args.start_page - 1 + args.max_pages_per_pdf)
        pages = list(range(args.start_page, last + 1))
        existing = read_page_records(out, pdf.doc_id, pages)
        todo = []
        for pno in pages:
            r = existing.get(pno)
            if r:
                if r.get("status") == "ok":
                    continue
                if not args.retry_failed:
                    continue
            todo.append(pno)
        selected[pdf.doc_id] = todo

    config = {
        "pdf_dir": str(pdf_dir),
        "out": str(out),
        "homr_bin": homr_bin,
        "jobs": args.jobs,
        "dpi": args.dpi,
        "max_width": args.max_width,
        "batch_pages": args.batch_pages,
        "timeout_sec": args.timeout_sec,
        "started_at": time.strftime("%Y-%m-%d %H:%M:%S"),
    }

    if not args.report_only:
        jobs = []
        for pdf in infos:
            todo = selected[pdf.doc_id]
            # 尽量把已成功的批次跳过（按连续块分组）
            for i in range(0, len(todo), args.batch_pages):
                block = todo[i : i + args.batch_pages]
                jobs.append(batch_job(pdf, block, args, homr_bin))
        # Interleave batches across PDFs so partial progress covers every book, not just the
        # first few. (A page-aligned block from each document is scheduled before later blocks.)
        jobs.sort(key=lambda j: (j["pages"][0], j["doc_id"]))
        print(
            f"{len(infos)} 份去重 PDF，共 {sum(len(v) for v in selected.values())} 页待跑，{len(jobs)} 个批次，"
            f"{args.jobs} 路并发",
            flush=True,
        )
        done = 0
        t0 = time.monotonic()
        with concurrent.futures.ProcessPoolExecutor(max_workers=args.jobs) as pool:
            futs = {pool.submit(process_batch, j): j for j in jobs}
            for fut in concurrent.futures.as_completed(futs):
                j = futs[fut]
                try:
                    recs = fut.result()
                    statuses = {r["status"]: 0 for r in recs}
                    for r in recs:
                        statuses[r["status"]] += 1
                    print(
                        f"[{done + len(recs):4d}/{sum(len(v) for v in selected.values())}] "
                        f"{j['doc_id']} p{j['pages'][0]:04d}-{j['pages'][-1]:04d} {statuses} "
                        f"elapsed={time.monotonic() - t0:.0f}s",
                        flush=True,
                    )
                    done += len(recs)
                except Exception as exc:
                    print(f"[FAIL] {j['doc_id']} {j['pages']}: {exc}", flush=True)
        print(f"识别完成，用时 {time.monotonic() - t0:.0f}s", flush=True)
    write_reports(out, infos, config)


if __name__ == "__main__":
    main()
