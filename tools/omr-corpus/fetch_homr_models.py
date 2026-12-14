#!/usr/bin/env python3
"""下载并校验 homr 1.0.0 的 6 个 ONNX 模型，解压到已安装的 homr 包目录。

背景：P0 时直连 GitHub release 被限速到 ~60 KB/s 且经常超时；本脚本用 GitHub API 拿
release asset 的 302 签名 CDN 地址，再对单个文件做 4 MiB 并行 Range 分段下载（CDN 支持
Range），实测大幅加快。只用于本机评测环境；模型不进仓库。

用法（使用装了 homr[cpu] 的 venv 的 Python；需要 certifi/requests 可用）：
  ~/.cache/homr-venv/bin/python tools/omr-corpus/fetch_homr_models.py \
      --homr-package ~/.cache/homr-venv/lib/python3.12/site-packages/homr

如网络环境不允许直连，可先手动下载 6 个 zip 放进 --cache，脚本会跳过 HTTP 下载但仍校验/解压。
"""
import argparse
import concurrent.futures
import json
import os
import time
import urllib.request
import zipfile
from pathlib import Path

API = "https://api.github.com/repos/liebharc/homr/releases/tags/onnx_checkpoints"
# zip 文件名 -> homr 包内子目录
ASSETS = {
    "segnet_308-3296ccd40960f90ca6ab9c035cca945675d30a0f.zip": "segmentation",
    "encoder_pytorch_model_617-b37c78a93962ecd3b4d64c17c1e4e9452e695497.zip": "transformer",
    "decoder_pytorch_model_617-b37c78a93962ecd3b4d64c17c1e4e9452e695497.zip": "transformer",
    "staff_relations_pdmx2-cc40992a36690003f7ed2bebe197016f19242fa6.zip": "staff_relations",
    "staff_pieces_h1-165e413e0edb2d8d2486e2bface8f345e6641ec9.zip": "staff_relations",
    "numbers_v1.zip": "number_recognition",
}
CHUNK = 4 * 1024 * 1024
WORKERS = 8


def get_json(url: str):
    req = urllib.request.Request(url, headers={"User-Agent": "guitar-score-homr-benchmark"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read())


def resolve_cdn(asset_id: int) -> str:
    """向 API 要 asset 的 302 Location（签名 CDN 地址），不跟随重定向。"""
    req = urllib.request.Request(
        f"https://api.github.com/repos/liebharc/homr/releases/assets/{asset_id}",
        headers={"Accept": "application/octet-stream", "User-Agent": "guitar-score-homr-benchmark"},
    )
    opener = urllib.request.build_opener(_NoRedirect)
    try:
        opener.open(req, timeout=30)
        raise RuntimeError("GitHub API 没有返回重定向")
    except urllib.error.HTTPError as e:
        if e.code not in (301, 302, 303, 307, 308):
            raise
        return e.headers["Location"]


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def fetch_chunk(url: str, start: int, end: int, dest: Path, tries: int = 5) -> None:
    last = None
    for i in range(tries):
        try:
            req = urllib.request.Request(url, headers={"Range": f"bytes={start}-{end}"})
            with urllib.request.urlopen(req, timeout=120) as r:
                data = r.read()
            if len(data) != end - start + 1:
                raise IOError(f"短读：{len(data)} != {end - start + 1}")
            dest.write_bytes(data)
            return
        except Exception as e:  # noqa: BLE001
            last = e
            time.sleep(2 * (i + 1))
    raise RuntimeError(f"分段下载失败 {start}-{end}: {last}")


def download(asset: dict, cache: Path) -> Path:
    dest = cache / asset["name"]
    size = asset["size"]
    if dest.is_file() and dest.stat().st_size == size and zipfile.is_zipfile(dest):
        return dest
    cdn = resolve_cdn(asset["id"])
    parts_dir = cache / (asset["name"] + ".parts")
    parts_dir.mkdir(parents=True, exist_ok=True)
    jobs = []
    for i, start in enumerate(range(0, size, CHUNK)):
        end = min(size - 1, start + CHUNK - 1)
        part = parts_dir / f"{i:05d}"
        if part.is_file() and part.stat().st_size == end - start + 1:
            continue
        jobs.append((cdn, start, end, part))
    print(f"下载 {asset['name']}（{size / 1e6:.1f} MB，{len(jobs)} 段）", flush=True)
    if jobs:
        with concurrent.futures.ThreadPoolExecutor(WORKERS) as ex:
            list(ex.map(lambda j: fetch_chunk(*j), jobs))
    tmp = cache / (asset["name"] + ".tmp")
    with open(tmp, "wb") as out:
        for part in sorted(parts_dir.iterdir()):
            out.write(part.read_bytes())
    os.replace(tmp, dest)
    for part in parts_dir.iterdir():
        part.unlink()
    parts_dir.rmdir()
    with zipfile.ZipFile(dest) as z:
        bad = z.testzip()
        if bad is not None:
            raise RuntimeError(f"{dest} 校验失败：{bad}")
    return dest


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--homr-package", required=True, help="site-packages/homr 目录")
    ap.add_argument("--cache", default="~/.cache/homr-download")
    args = ap.parse_args()
    pkg = Path(args.homr_package).expanduser()
    if not (pkg / "__init__.py").is_file():
        raise SystemExit(f"不是 homr 包目录：{pkg}（先 uv pip install 'homr[cpu]==1.0.0'）")
    cache = Path(args.cache).expanduser()
    cache.mkdir(parents=True, exist_ok=True)
    assets = {a["name"]: a for a in get_json(API)["assets"]}
    for name, sub in ASSETS.items():
        asset = assets[name]
        zpath = download(asset, cache)
        with zipfile.ZipFile(zpath) as z:
            for member in z.namelist():
                if not member.endswith(".onnx") or "/" in member or ".." in member:
                    continue
                out = pkg / sub / member
                out.parent.mkdir(parents=True, exist_ok=True)
                out.write_bytes(z.read(member))
                print(f"  → {out}")
    print("完成。")


if __name__ == "__main__":
    main()
