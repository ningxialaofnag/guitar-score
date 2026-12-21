from pathlib import Path
import numpy as np
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
from homr.transformer.configs import Config
from homr.staff_parsing import prepare_staff_image, parse_staff_tromr, read_numbers
from homr.staff_regions import StaffRegions

out = Path('/tmp/r207-step4/ostaffs')
otok = Path('/tmp/r207-step4/otokens')
out.mkdir(parents=True, exist_ok=True)
otok.mkdir(parents=True, exist_ok=True)
cfg = ProcessingConfig(False, False, False, False, -1, False, False, False, False)
tc = Config(); tc.use_gpu_inference = False; tc.use_coreml_encoder = False
pages = [int(x) for x in __import__('sys').argv[1:]] or list(range(1, 11))
for i in pages:
    path = f'/tmp/gs-quality/sueno/pages/p{i:02d}.png'
    multi, image, debug, title_future, nst, mapping = detect_staffs_in_image(path, cfg)
    multi = repair_systems(debug, multi)
    regions = StaffRegions(multi)
    idx = 0
    for row in multi:
        for staff in row.staffs:
            staff_image, transformed, to_page = prepare_staff_image(debug, idx, staff, image, regions)
            assert staff_image.dtype == np.uint8 and staff_image.ndim == 2, (staff_image.dtype, staff_image.shape)
            (out / f'p{i:02d}_staff{idx:02d}.gray').write_bytes(np.ascontiguousarray(staff_image).tobytes())
            with (out / f'p{i:02d}_staff{idx:02d}.meta').open('w') as f:
                f.write(f'{staff_image.shape[1]} {staff_image.shape[0]}\n')
            res = parse_staff_tromr(staff_image=staff_image, staff=transformed, config=tc)
            with (otok / f'p{i:02d}_staff{idx:02d}.before.tsv').open('w') as f:
                for s in res:
                    f.write('\t'.join([str(x) if x is not None else 'None' for x in [s.rhythm,s.pitch,s.lift,s.articulation,s.slur,s.position]]) + '\n')
            res = read_numbers(staff_image, res, transformed)
            with (otok / f'p{i:02d}_staff{idx:02d}.tsv').open('w') as f:
                for s in res:
                    f.write('\t'.join([str(x) if x is not None else 'None' for x in [s.rhythm,s.pitch,s.lift,s.articulation,s.slur,s.position]]) + '\n')
            print(f'p{i:02d} staff{idx:02d} shape={staff_image.shape} raw_tokens={len(res)}', flush=True)
            idx += 1
