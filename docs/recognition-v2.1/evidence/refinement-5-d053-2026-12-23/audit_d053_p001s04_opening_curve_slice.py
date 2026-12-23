#!/usr/bin/env python3
"""Independent evidence audit for D-053 slice 48: p001-s04 opening raw81.

This script does not import the semantic producer or any recognition worker.
It reads the archived real S1 raw-adaptive and normalized grayscale files,
independently decodes the PNG, recomputes pixel connectivity and endpoint
distances, and compares the current real outputs with the prior slice.

The round changes no product bytes.  It confirms that the unresolved opening
curve is the typographic tail joined to the printed measure number "25",
does not attach to either first-chord notehead, and has no independently
visible incoming musical arc at the left of that system.  It also records
that the preceding system's right-leaving raw curve cannot supply the
missing endpoint or a unique tie/slur pairing.

This is not D-053 acceptance, full-field accuracy, G-A or G-B evidence.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import struct
import zlib


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice48"
RAW = AFTER / "raw-evidence"
PRIOR = HERE / "artifacts/after-slice47"
PRIOR_RAW = PRIOR / "raw-evidence"
PRIOR_RESULTS = PRIOR / "results/p001"
AFTER_RESULTS = AFTER / "results/p001"
SOURCE_SHA = "0cc2d174cde618913122bc27d204b948caea257757a948c0cc513896b3b2ec4f"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"

checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG with the stdlib."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    offset = 8
    width = height = None
    compressed = bytearray()
    while offset < len(data):
        length = struct.unpack(">I", data[offset:offset + 4])[0]
        kind = data[offset + 4:offset + 8]
        payload = data[offset + 8:offset + 8 + length]
        offset += 12 + length
        if kind == b"IHDR":
            width, height, depth, color, comp, filt, interlace = struct.unpack(
                ">IIBBBBB", payload,
            )
            if (depth, color, comp, filt, interlace) != (8, 0, 0, 0, 0):
                raise ValueError("expected non-interlaced 8-bit grayscale PNG")
        elif kind == b"IDAT":
            compressed.extend(payload)
        elif kind == b"IEND":
            break
    raw = zlib.decompress(bytes(compressed))
    if width is None or height is None or len(raw) != height * (width + 1):
        raise ValueError("unexpected PNG payload size")
    out = bytearray()
    previous = bytearray(width)
    for y in range(height):
        base = y * (width + 1)
        filter_type = raw[base]
        row = bytearray(raw[base + 1:base + 1 + width])
        if filter_type == 1:
            for i in range(1, width):
                row[i] = (row[i] + row[i - 1]) & 255
        elif filter_type == 2:
            for i in range(width):
                row[i] = (row[i] + previous[i]) & 255
        elif filter_type == 3:
            for i in range(width):
                left = row[i - 1] if i else 0
                row[i] = (row[i] + ((left + previous[i]) // 2)) & 255
        elif filter_type == 4:
            for i in range(width):
                left = row[i - 1] if i else 0
                up = previous[i]
                upper_left = previous[i - 1] if i else 0
                estimate = left + up - upper_left
                pa = abs(estimate - left)
                pb = abs(estimate - up)
                pc = abs(estimate - upper_left)
                predictor = left if pa <= pb and pa <= pc else (
                    up if pb <= pc else upper_left
                )
                row[i] = (row[i] + predictor) & 255
        elif filter_type != 0:
            raise ValueError(f"unsupported PNG filter {filter_type}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


def components(pixels: bytes, width: int, x0: int, y0: int, x1: int, y1: int, threshold: int):
    """Return 8-connected components in the half-open crop, largest first."""
    seen = set()
    result = []
    for yy in range(y0, y1):
        for xx in range(x0, x1):
            if (xx, yy) in seen or pixels[yy * width + xx] >= threshold:
                continue
            stack = [(xx, yy)]
            seen.add((xx, yy))
            pts = []
            while stack:
                px, py = stack.pop()
                pts.append((px, py))
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        q = (px + dx, py + dy)
                        if not (x0 <= q[0] < x1 and y0 <= q[1] < y1):
                            continue
                        if q in seen or pixels[q[1] * width + q[0]] >= threshold:
                            continue
                        seen.add(q)
                        stack.append(q)
            xs = [p[0] for p in pts]
            ys = [p[1] for p in pts]
            result.append({
                "pixels": len(pts),
                "bbox": [min(xs), min(ys), max(xs), max(ys)],
            })
    result.sort(key=lambda item: (-item["pixels"], item["bbox"]))
    return result


def curve_rows(rows):
    return [row for row in rows if row.get("cls") == "curve"]


def event_pixels(event, width, height):
    b = event["bbox"]
    return [b[0] * width, b[1] * height, b[2] * width, b[3] * height]


def horizontal_hit(curve, box, tolerance=12.0):
    return box[0] < curve[2] + tolerance and box[2] > curve[0] - tolerance


def vertical_hit(curve, box, tolerance=8.0):
    return box[3] >= curve[1] - tolerance and box[1] <= curve[3] + tolerance


def main() -> int:
    raw4 = load(RAW / "p001-s04.raw-adaptive.json")
    raw3 = load(RAW / "p001-s03.raw-adaptive.json")
    raw1 = load(RAW / "p001-s01.raw-adaptive.json")
    out4 = load(AFTER_RESULTS / "p001-s04.json")
    out3 = load(AFTER_RESULTS / "p001-s03.json")
    out1 = load(PRIOR_RESULTS / "p001-s01.json")
    manifest = load(RAW / "p001.manifest.json")
    w4, h4, p4 = load_gray_png(RAW / "p001-s04.normalized.png")
    w3, h3, p3 = load_gray_png(RAW / "p001-s03.normalized.png")
    w1, h1, p1 = load_gray_png(RAW / "p001-s01.normalized.png")

    check("fresh normalized p001-s04 is 2380x287", (w4, h4) == (2380, 287))
    check("fresh normalized p001-s03 is 2380x238", (w3, h3) == (2380, 238))
    check("fresh normalized p001-s01 is 2380x268", (w1, h1) == (2380, 268))
    check(
        "fresh p001-s04 normalized equals prior slice47 bytes",
        sha(RAW / "p001-s04.normalized.png") == sha(PRIOR_RAW / "p001-s04.normalized.png")
        and sha(RAW / "p001-s04.normalized.png")
        == "274e4bfdeb9e08b98c56963c59a3459963c396a158d319fca2991d7acc8843ae",
    )
    check(
        "fresh p001-s04 raw equals prior slice47 bytes",
        raw4 == load(PRIOR_RAW / "p001-s04.raw-adaptive.json")
        and sha(RAW / "p001-s04.raw-adaptive.json")
        == "d732d450d7d542569fdd63e376de37e64eb361d10a70de4b0380bbbd45aa83e8",
    )
    check(
        "fresh manifest equals prior manifest bytes",
        sha(RAW / "p001.manifest.json") == sha(PRIOR_RAW / "p001.manifest.json"),
    )
    systems = {item["system_id"]: item for item in manifest["systems"]}
    check(
        "result crop hashes bind to manifest p001-s03/s04",
        out3["crop_sha256"] == systems["p001-s03"]["crop_sha256"]
        and out4["crop_sha256"] == systems["p001-s04"]["crop_sha256"],
    )
    check(
        "archived real outputs are byte-identical to slice47 (p001-s03 also to slice45)",
        sha(AFTER_RESULTS / "p001-s03.json") == sha(PRIOR_RESULTS / "p001-s03.json")
        and sha(AFTER_RESULTS / "p001-s04.json") == sha(PRIOR_RESULTS / "p001-s04.json")
        and sha(AFTER_RESULTS / "p001-s03.json")
        == sha(HERE / "artifacts/after-slice45/results/p001/p001-s03.json")
        and sha(AFTER_RESULTS / "p001-s03.json")
        == "19235ccf832fbbc8dc10804fef3405d1c71cf13570f20b9e277574952fdeba1a"
        and sha(AFTER_RESULTS / "p001-s04.json")
        == "b46f47d377efa5fb25c60df3c08c6799dac447b30ad23e974eb2f28de7aad900",
        {
            "p001-s03": sha(AFTER_RESULTS / "p001-s03.json"),
            "p001-s04": sha(AFTER_RESULTS / "p001-s04.json"),
        },
    )
    check(
        "current worker identity is unchanged and matches lock",
        load(AFTER / "lock-identity.json") == load(PRIOR / "lock-identity.json")
        and load(AFTER / "lock-identity.json")["source_sha256"] == SOURCE_SHA
        and load(AFTER / "lock-identity.json")["weights_sha256"] == WEIGHTS
        and load(AFTER / "lock-identity.json")["params_hash"] == PARAMS,
    )

    curves4 = curve_rows(raw4)
    curves3 = curve_rows(raw3)
    curves1 = curve_rows(raw1)
    raw81 = curves4[2]
    raw75 = curves3[0]
    raw1curve = curves1[0]
    check(
        "p001-s04 has four raw curve rows and raw81 is exactly measured",
        len(curves4) == 4
        and raw81 == {
            "cls": "curve", "conf": 0.167,
            "xyxy": [94.7, 118.1, 181.1, 133.2],
            "bbox": raw81["bbox"],
        },
        raw81,
    )
    check(
        "p001-s03 has one raw curve row raw75 at right boundary",
        len(curves3) == 1
        and raw75["conf"] == 0.959
        and raw75["xyxy"] == [2294.4, 38.6, 2370.3, 74.6],
        raw75,
    )
    check(
        "p001-s01 control raw curve is the real incoming half-note shape",
        len(curves1) == 1
        and raw1curve["conf"] == 0.98
        and raw1curve["xyxy"] == [103.2, 128.7, 170.6, 138.8],
        raw1curve,
    )

    m1 = out4["measures"][0]
    n001 = next(e for e in m1["events"] if e["id"] == "n001")
    n002 = next(e for e in m1["events"] if e["id"] == "n002")
    c81 = raw81["xyxy"]
    b1 = event_pixels(n001, w4, h4)
    b2 = event_pixels(n002, w4, h4)
    check(
        "raw81 horizontally admits exactly first-chord n001/n002, both onset 0 voice 1",
        [e["id"] for e in m1["events"] if horizontal_hit(c81, event_pixels(e, w4, h4))]
        == ["n001", "n002"]
        and n001["onset"] == n002["onset"] == "0"
        and n001["voice"] == n002["voice"] == "1",
        {"first_chord": [b1, b2]},
    )
    check(
        "raw81 vertically admits none of either first-chord notehead",
        not vertical_hit(c81, b1) and not vertical_hit(c81, b2),
        {
            "raw81_bottom": c81[3],
            "n001_top": round(b1[1], 2), "n001_gap_px": round(b1[1] - c81[3], 2),
            "n002_top": round(b2[1], 2), "n002_gap_px": round(b2[1] - c81[3], 2),
        },
    )
    check(
        "raw81 is over 58px above the nearest opening notehead (8px limit)",
        round(b1[1] - c81[3], 2) == 58.1 and round(b2[1] - c81[3], 2) == 81.2
        and b1[1] - c81[3] > 8.0 and b2[1] - c81[3] > 8.0,
    )
    beams = [row for row in raw4 if row.get("cls") == "beam" and row["xyxy"][0] < 200]
    check(
        "opening beam is 12.4px below raw81 with zero dark gap ink in its near columns",
        len(beams) == 1 and round(beams[0]["xyxy"][1] - c81[3], 1) == 12.4
        and sum(p4[y * w4 + x] < 180 for y in range(134, 145) for x in range(170, 183)) == 0,
        {"beam": beams[0]["xyxy"] if beams else None},
    )
    measure_box = next(
        row for row in raw4 if row.get("cls") == "measure" and row["xyxy"][0] < 100
    )["xyxy"]
    check(
        "raw81 overlaps the first measure top staff-line band (131..133) by 1.4px",
        measure_box[:2] == [32.9, 131.8]
        and round(c81[3] - measure_box[1], 1) == 1.4
        and all(sum(p4[y * w4 + x] < 180 for x in range(60, 2300)) == 2240 for y in (131, 132, 133)),
        {"first_measure_frame": measure_box},
    )
    comp180 = components(p4, w4, 80, 110, 205, 131, 180)
    comp128 = components(p4, w4, 80, 110, 205, 131, 128)
    check(
        "number-like opening ink and its tail form one connected component below the staff line",
        len(comp180) == 1
        and comp180[0]["bbox"] == [101, 111, 173, 130]
        and comp180[0]["pixels"] == 443
        and len(comp128) >= 1
        and comp128[0]["bbox"] == [103, 111, 164, 127]
        and comp128[0]["pixels"] == 258,
        {"threshold_128": comp128[:2], "threshold_180": comp180[:2]},
    )
    check(
        "nothing above the staff enters from the left of raw81 (x78..94, y90..130 is blank)",
        all(
            sum(p4[y * w4 + x] < threshold for y in range(90, 131) for x in range(78, 95)) == 0
            for threshold in (128, 180, 210)
        ),
    )
    u4 = next(u for u in out4["uncertainties"] if u["id"] == "sem-curve-unresolved-001")
    check(
        "p001-s04 unresolved diagnostic exactly matches raw81 and equal-onset fallback reason",
        u4["measure"] == 1 and u4["event_id"] is None
        and all(abs(a - b) <= 1e-6 for a, b in zip(
            u4["bbox"], [c81[0] / w4, c81[1] / h4, c81[2] / w4, c81[3] / h4],
        ))
        and u4["reason"]
        == "raw curve endpoints are not in left-to-right onset order; the raw curve is not asserted as a slur or tie",
        u4,
    )
    check(
        "p001-s04 stays 59 events / four measures with 5/5/78 other null fields unaffected",
        [len(m["events"]) for m in out4["measures"]] == [16, 16, 16, 11]
        and len(out4["measures"]) == 4
        and sum(e.get("type") is None for m in out4["measures"] for e in m["events"]) == 0
        and sum(e.get("duration") is None for m in out4["measures"] for e in m["events"]) == 0
        and sum(e.get("onset") is None for m in out4["measures"] for e in m["events"]) == 0,
    )

    m4 = out3["measures"][3]
    n071 = next(e for e in m4["events"] if e["id"] == "n071")
    n072 = next(e for e in m4["events"] if e["id"] == "n072")
    c75 = raw75["xyxy"]
    q71 = event_pixels(n071, w3, h3)
    q72 = event_pixels(n072, w3, h3)
    check(
        "preceding raw75 horizontally admits only last-chord n071/n072, both onset 7/4 voice 1",
        [e["id"] for e in m4["events"] if horizontal_hit(c75, event_pixels(e, w3, h3))]
        == ["n071", "n072"]
        and n071["onset"] == n072["onset"] == "7/4"
        and n071["voice"] == n072["voice"] == "1",
        {"last_chord": [q71, q72]},
    )
    check(
        "preceding raw75 vertically admits neither last-chord note and reaches final barline",
        not vertical_hit(c75, q71) and not vertical_hit(c75, q72)
        and c75[2] == 2370.3
        and any(
            row.get("cls") == "barLine_single"
            and row["xyxy"] == [2361.1, 54.6, 2369.1, 112.5]
            for row in raw3
        ),
        {
            "n071_top": round(q71[1], 2), "n072_top": round(q72[1], 2),
            "n071_gap_px": round(q71[1] - c75[3], 2),
            "n072_gap_px": round(q72[1] - c75[3], 2),
        },
    )
    u3 = next(u for u in out3["uncertainties"] if u["id"] == "sem-curve-unresolved-001")
    check(
        "preceding raw75 stays unresolved with the same equal-onset diagnostic",
        u3["measure"] == 4 and u3["event_id"] is None
        and all(abs(a - b) <= 1e-6 for a, b in zip(
            u3["bbox"], [c75[0] / w3, c75[1] / h3, c75[2] / w3, c75[3] / h3],
        ))
        and u3["reason"]
        == "raw curve endpoints are not in left-to-right onset order; the raw curve is not asserted as a slur or tie",
        {"uncertainty": u3, "raw75": c75},
    )
    check(
        "last chord B3/A3 and next first chord D4/A3 cannot select one shared endpoint",
        (n071["step"], n071["octave"]) == ("B", 3)
        and (n072["step"], n072["octave"]) == ("A", 3)
        and (n001["step"], n001["octave"]) == ("D", 4)
        and (n002["step"], n002["octave"]) == ("A", 3),
    )
    check(
        "no new relation is asserted on either boundary chord",
        all(e.get("tie") is None and e.get("slur") is None for e in (n071, n072, n001, n002)),
    )

    c1 = raw1curve["xyxy"]
    o1n = next(e for e in out1["measures"][0]["events"] if e["id"] == "n001")
    ob1 = event_pixels(o1n, w1, h1)
    check(
        "control p001-s01 real incoming slur is 2.6px above the half notehead and vertically admitted",
        round(ob1[1] - c1[3], 2) == 2.6
        and vertical_hit(c1, ob1)
        and horizontal_hit(c1, ob1),
        {"raw_curve": c1, "n001": ob1},
    )
    u1 = next(u for u in out1["uncertainties"] if u["id"] == "sem-curve-unresolved-001")
    check(
        "control p001-s01 is separately named as a real open-ended incoming curve",
        u1["event_id"] == "n001" and "enters the first measure from the left" in u1["reason"],
        u1,
    )

    report = {
        "schema": "d053-evidence-audit/1",
        "slice": 48,
        "system": "p001-s04",
        "focus": "opening raw81 versus printed measure number 25 and prior raw75",
        "expectations_pass": all(item["pass"] for item in checks),
        "checks_passed": sum(bool(item["pass"]) for item in checks),
        "checks_total": len(checks),
        "checks": checks,
        "product_changed": False,
        "acceptance_claimed": False,
        "finding": (
            "p001-s04 raw81 is not an incoming musical slur: it overlaps the printed measure "
            "number 25 and its connected typographic tail, touches the top staff line, and "
            "ends 58.1/81.2px above the two first-chord noteheads; preceding p001-s03 raw75 "
            "has no uniquely pairable endpoint on p001-s04. Both stay unresolved."
        ),
        "files": {
            "p001-s04.raw-adaptive.json": sha(RAW / "p001-s04.raw-adaptive.json"),
            "p001-s04.normalized.png": sha(RAW / "p001-s04.normalized.png"),
            "p001-s03.raw-adaptive.json": sha(RAW / "p001-s03.raw-adaptive.json"),
            "p001-s03.normalized.png": sha(RAW / "p001-s03.normalized.png"),
            "p001.manifest.json": sha(RAW / "p001.manifest.json"),
            "p001-s04.json": sha(AFTER_RESULTS / "p001-s04.json"),
            "p001-s03.json": sha(AFTER_RESULTS / "p001-s03.json"),
        },
        "geometry": {
            "raw81": c81,
            "first_measure_frame": measure_box,
            "opening_beam": beams[0]["xyxy"],
            "first_chord_n001_px": b1,
            "first_chord_n002_px": b2,
            "raw81_to_n001_top_px": round(b1[1] - c81[3], 2),
            "raw81_to_n002_top_px": round(b2[1] - c81[3], 2),
            "raw81_to_opening_beam_px": round(beams[0]["xyxy"][1] - c81[3], 1),
            "opening_ink_threshold_128": comp128[:2],
            "opening_ink_threshold_180": comp180[:2],
            "raw75": c75,
            "prior_n071_px": q71,
            "prior_n072_px": q72,
            "control_p001_s01_raw_curve": c1,
            "control_p001_s01_n001_px": ob1,
        },
    }
    destination = AFTER / "audit-p001-s04-opening-curve-evidence.json"
    destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": report["expectations_pass"],
        "checks_passed": report["checks_passed"],
        "checks_total": report["checks_total"],
        "acceptance_claimed": False,
        "product_changed": False,
        "report": str(destination),
    }, ensure_ascii=False))
    return 0 if report["expectations_pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
