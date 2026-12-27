#!/usr/bin/env python3
"""把 oemer==0.1.8 的 sklearn RBF-SVC 符号分类器导出为 core/omr 的 GSVM 二进制格式。

oemer 的 4 个符号分类器（`sklearn_models/*.model`）是 joblib pickle 里的 dict：
`{model: SVC(kernel='rbf'), w: 40, h: 70, class_map: {0: 'gclef', ...}}`。
推理只用到 SVC 的以下字段：`_gamma`、`classes_`、`n_support_`、
`support_vectors_`、`_dual_coef_`、`_intercept_`。本脚本把它们按下面的字节布局写出
（小端；Kotlin 侧 `OmrSvmModel.decode` 逐字段对齐）：

    magic            4 字节  "GSVM"
    version          u32     1
    width            u32     目标宽（40）
    height           u32     目标高（70）
    featureSize      u32     width * height（2800）
    gamma            f64
    classCount       u32     K
    classNames       K × (u32 字节长度 + UTF-8 名字)
    supportCount     u32     总支持向量数
    nSupport         K × u32 每类支持向量数（按 classes_ 顺序）
    intercept        P × f64 P = K*(K-1)/2；成对顺序 (0,1),(0,2),…,(0,K-1),(1,2),…
    dualCoef         (K-1) × totalSV 个 f64（行主序，行 = sv_coef 行）
    supportVectors   totalSV × featureSize 个 u8（原始 0..255 灰度，已验证全是整数）

为什么支持向量用 u8：4 个模型的 support_vectors_ 都是 0..255 的整数值（float64 存储），
u8 无损且把 4 个模型合计从 34.8 MB（double）降到 4.4 MB。dualCoef/intercept/gamma
保留 float64，让 Kotlin 端用 Double 计算时与 sklearn 的决策值一致到 1e-14 量级。

用法（需要 numpy + scikit-learn 才读得动 pickle）：

    python export_gsvm.py --models-dir core/omr/models/sklearn_models --out-dir /tmp/gsvm
    python export_gsvm.py ... --cases 64 --seed 12345   # 额外写 <name>.cases.tsv 供 JVM 校验
    python export_gsvm.py ... --verify                  # 用纯 Python 解码器与 sklearn 对比

说明：`--cases` 生成的 2800 维特征由固定 LCG 生成（与 Kotlin 测试逐字节一致），
expected label 来自 sklearn 的 `model.predict`，用来验证 Kotlin 实现（包括
one-vs-one 投票）与 sklearn 完全一致。没有验证集时不要把真实模型权重提交进仓库
（许可见 docs/handoff/oemer-spike.md 第 6 节）。
"""
import argparse
import pickle
import struct
import sys
import warnings

import numpy as np

MAGIC = b"GSVM"
VERSION = 1
NAMES = ["clef", "rests", "rests_above8", "sfn"]


def generate_cases(seed, count, dims):
    """固定 LCG：state = (state*1103515245 + 12345) & 0x7fffffff；feature = (state >> 16) & 0xFF。

    与 Kotlin 测试里的 OmrSvmFixtureCases 生成器一致（都从 state=seed 开始，逐特征推进）。
    """
    state = seed & 0x7FFFFFFF
    rows = []
    for _ in range(count):
        row = []
        for _ in range(dims):
            state = (state * 1103515245 + 12345) & 0x7FFFFFFF
            row.append((state >> 16) & 0xFF)
        rows.append(row)
    return np.array(rows, dtype=np.float64)


def encode(name, info):
    model = info["model"]
    width, height = int(info["w"]), int(info["h"])
    feature_size = width * height
    classes = [int(c) for c in model.classes_]
    if classes != list(range(len(classes))):
        raise SystemExit(f"{name}: classes_ 必须是 0..K-1：{classes}")
    class_map = info["class_map"]
    class_names = [str(class_map[i]) for i in classes]
    if model.kernel != "rbf":
        raise SystemExit(f"{name}: 只支持 rbf 核，实际 {model.kernel}")
    sv = model.support_vectors_
    if sv.shape[1] != feature_size:
        raise SystemExit(f"{name}: 支持向量维度 {sv.shape[1]} != {feature_size}")
    if not np.all(sv == np.floor(sv)) or sv.min() < 0 or sv.max() > 255:
        raise SystemExit(f"{name}: 支持向量不是 0..255 整数，无法按 u8 无损导出")
    total = int(model.n_support_.sum())
    if total != sv.shape[0]:
        raise SystemExit(f"{name}: n_support_ 之和 {total} != support_vectors_ 行数 {sv.shape[0]}")

    out = bytearray()
    out += MAGIC
    out += struct.pack("<I", VERSION)
    out += struct.pack("<III", width, height, feature_size)
    out += struct.pack("<d", float(model._gamma))
    out += struct.pack("<I", len(classes))
    for cname in class_names:
        raw = cname.encode("utf-8")
        out += struct.pack("<I", len(raw)) + raw
    out += struct.pack("<I", total)
    out += struct.pack(f"<{len(classes)}I", *[int(v) for v in model.n_support_])
    intercept = np.asarray(model._intercept_, dtype=np.float64)
    dual = np.asarray(model._dual_coef_, dtype=np.float64)
    out += intercept.astype("<f8").tobytes()
    out += dual.astype("<f8").tobytes()
    out += sv.astype(np.uint8).tobytes()
    return bytes(out), class_names, float(model._gamma), [int(v) for v in model.n_support_], dual, intercept


def decode(blob):
    """独立解码器：用于 --verify，和 Kotlin 侧字段顺序保持一致。"""
    pos = 0

    def take(n):
        nonlocal pos
        if pos + n > len(blob):
            raise ValueError("truncated")
        chunk = blob[pos:pos + n]
        pos += n
        return chunk

    if take(4) != MAGIC:
        raise ValueError("bad magic")
    (version,) = struct.unpack("<I", take(4))
    if version != VERSION:
        raise ValueError("bad version")
    width, height, feature_size = struct.unpack("<III", take(12))
    (gamma,) = struct.unpack("<d", take(8))
    (k,) = struct.unpack("<I", take(4))
    names = []
    for _ in range(k):
        (n,) = struct.unpack("<I", take(4))
        names.append(take(n).decode("utf-8"))
    (total,) = struct.unpack("<I", take(4))
    n_support = list(struct.unpack(f"<{k}I", take(4 * k)))
    pairs = k * (k - 1) // 2
    intercept = np.frombuffer(take(8 * pairs), dtype="<f8")
    dual = np.frombuffer(take(8 * (k - 1) * total), dtype="<f8").reshape(k - 1, total)
    sv = np.frombuffer(take(total * feature_size), dtype=np.uint8).reshape(total, feature_size)
    if pos != len(blob):
        raise ValueError("trailing bytes")
    return dict(width=width, height=height, feature_size=feature_size, gamma=gamma,
                names=names, total=total, n_support=n_support,
                intercept=intercept, dual=dual, sv=sv)


def decode_predict(dec, features):
    """按 GSVM 解码结果算决策与 one-vs-one 投票（与 Kotlin 算法一致）。"""
    x = np.asarray(features, dtype=np.float64)
    sv = dec["sv"].astype(np.float64)
    k = np.exp(-dec["gamma"] * ((x[None, :] - sv) ** 2).sum(axis=1))
    k_classes = len(dec["names"])
    start = np.concatenate([[0], np.cumsum(dec["n_support"])[:-1]])
    total = dec["total"]
    dual = dec["dual"]
    votes = np.zeros(k_classes, dtype=int)
    decisions = []
    p = 0
    for i in range(k_classes):
        for j in range(i + 1, k_classes):
            si, sj = start[i], start[j]
            ci, cj = dec["n_support"][i], dec["n_support"][j]
            val = (k[si:si + ci] @ dual[j - 1, si:si + ci]
                   + k[sj:sj + cj] @ dual[i, sj:sj + cj]
                   + dec["intercept"][p])
            decisions.append(val)
            if val > 0:
                votes[i] += 1
            else:
                votes[j] += 1
            p += 1
    label_index = int(np.argmax(votes))
    return dec["names"][label_index], decisions, votes


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--models-dir", required=True)
    ap.add_argument("--out-dir", required=True)
    ap.add_argument("--cases", type=int, default=0)
    ap.add_argument("--seed", type=int, default=12345)
    ap.add_argument("--verify", action="store_true")
    args = ap.parse_args()

    import os
    os.makedirs(args.out_dir, exist_ok=True)
    warnings.filterwarnings("ignore")
    for name in NAMES:
        path = os.path.join(args.models_dir, f"{name}.model")
        with open(path, "rb") as f:
            info = pickle.load(f)
        blob, class_names, gamma, n_support, dual, intercept = encode(name, info)
        out_path = os.path.join(args.out_dir, f"{name}.gsvm")
        with open(out_path, "wb") as f:
            f.write(blob)
        print(f"{name}: {len(blob)} bytes -> {out_path} classes={class_names} gamma={gamma:.9g} n_support={n_support}")
        model = info["model"]
        if args.cases > 0:
            features = generate_cases(args.seed, args.cases, info["w"] * info["h"])
            expected = [class_names[int(v)] for v in model.predict(features)]
            with open(os.path.join(args.out_dir, f"{name}.cases.tsv"), "w") as f:
                f.write(f"# seed={args.seed} cases={args.cases} dims={info['w'] * info['h']}\n")
                for label in expected:
                    f.write(label + "\n")
            print(f"  wrote {args.cases} cases (seed={args.seed})")
        if args.verify:
            dec = decode(blob)
            assert dec["names"] == class_names
            rng = np.random.default_rng(args.seed)
            x = rng.integers(0, 256, size=(32, info["w"] * info["h"])).astype(np.float64)
            sklearn_pred = model.predict(x)
            mine = [class_names.index(decode_predict(dec, row)[0]) for row in x]
            if list(sklearn_pred) != mine:
                mismatches = [(int(a), int(b)) for a, b in zip(sklearn_pred, mine) if a != b]
                raise SystemExit(f"{name}: verify 失败：{len(mismatches)} 个预测不一致（{mismatches[:5]}）")
            print(f"  verify ok: 32 random cases match sklearn")
    return 0


if __name__ == "__main__":
    sys.exit(main())
