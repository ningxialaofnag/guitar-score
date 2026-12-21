import hashlib, os, sys
from pathlib import Path
import cv2, numpy as np
from homr.autocrop import autocrop_with_offset
from homr.resize import resize_image
from homr.color_adjust import apply_clahe
from homr.main import get_predictions

out_root = Path('/tmp/r207-pipeline-ref')
out_root.mkdir(exist_ok=True)
for i in range(1, 11):
    p = Path(f'/tmp/gs-quality/sueno/pages/p{i:02d}.png')
    out = out_root / p.stem
    out.mkdir(exist_ok=True)
    bgr = cv2.imread(str(p))
    assert bgr is not None
    h, w = bgr.shape[:2]
    rgb = np.ascontiguousarray(bgr[:, :, ::-1])
    (out / 'input.rgb').write_bytes(rgb.tobytes())
    (out / 'meta.txt').write_text(f'{w} {h}\n')
    crop, (left, top) = autocrop_with_offset(bgr)
    ch, cw = crop.shape[:2]
    (out / 'offset.txt').write_text(f'{left} {top}\n')
    (out / 'after_autocrop.rgb').write_bytes(np.ascontiguousarray(crop[:, :, ::-1]).tobytes())
    resized = resize_image(crop)
    rh, rw = resized.shape[:2]
    (out / 'resize_meta.txt').write_text(f'{rw} {rh}\n')
    (out / 'after_resize.rgb').write_bytes(np.ascontiguousarray(resized[:, :, ::-1]).tobytes())
    clahe = apply_clahe(resized)
    (out / 'after_clahe.gray').write_bytes(clahe.tobytes())
    preds = get_predictions(resized, clahe, str(p), False, False)
    bits = (preds.staff.astype(np.uint8) | (preds.symbols.astype(np.uint8) << 1) |
            (preds.stems_rest.astype(np.uint8) << 2) | (preds.notehead.astype(np.uint8) << 3) |
            (preds.clefs_keys.astype(np.uint8) << 4))
    import gzip
    (out / 'segnet_bits.bin.gz').write_bytes(gzip.compress(np.ascontiguousarray(bits).tobytes()))
    print(p.stem, 'crop', (left, top), 'size', (w,h), '->', (cw,ch), '->', (rw,rh),
          'clahe_sha', hashlib.sha256(clahe.tobytes()).hexdigest()[:16],
          'seg_counts', {k:int(v.sum()) for k,v in {
              'staff': preds.staff,'symbols':preds.symbols,'stems_rest':preds.stems_rest,
              'notehead':preds.notehead,'clefs_keys':preds.clefs_keys}.items()}, flush=True)
