from pathlib import Path
import sys
import numpy as np
import cv2
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
from homr.staff_regions import StaffRegions
from homr.staff_parsing import (_calculate_region, _dewarp_staff, get_tr_omr_canvas_size,
    crop_image_and_return_new_top, remove_black_contours_at_edges_of_image, center_image_on_canvas)
from homr.staff_dewarping import dewarp_staff_image
from homr.transformer.configs import Config
from homr.staff_parsing import parse_staff_tromr, read_numbers

out = Path('/tmp/r207-step4/ostages')
out.mkdir(parents=True, exist_ok=True)
cfg = ProcessingConfig(False, False, False, False, -1, False, False, False, False)
tc = Config(); tc.use_gpu_inference = False; tc.use_coreml_encoder = False
pages = [int(x) for x in sys.argv[1:]] or [2]
def save(d, i, name, img):
    img = np.ascontiguousarray(img)
    (d / f's{i:02d}_{name}.gray').write_bytes(img.tobytes())
    (d / f's{i:02d}_{name}.meta').write_text(f'{img.shape[1]} {img.shape[0]}\n')

for pg in pages:
    path = f'/tmp/gs-quality/sueno/pages/p{pg:02d}.png'
    multi, image, debug, title_future, nst, mapping = detect_staffs_in_image(path, cfg)
    multi = repair_systems(debug, multi)
    regions = StaffRegions(multi)
    d = out / f'p{pg:02d}'
    d.mkdir(parents=True, exist_ok=True)
    idx = 0
    for row in multi:
        for staff in row.staffs:
            region = _calculate_region(staff, regions)
            image_dimensions = get_tr_omr_canvas_size((int(region[3] - region[1]), int(region[2] - region[0])))
            scaling_factor = image_dimensions[1] / (region[3] - region[1])
            page_shape = image.shape
            resized = cv2.resize(image, (int(image.shape[1] * scaling_factor), int(image.shape[0] * scaling_factor)))
            scaled_region = np.round(region * scaling_factor)
            region_step1 = np.array(scaled_region) + np.array([-10, -50, 10, 50])
            cropped1, top_left = crop_image_and_return_new_top(resized, *region_step1)
            region_step2 = np.array(scaled_region) - np.array([*top_left, *top_left])
            top_left_scaled = top_left / scaling_factor
            staff2 = _dewarp_staff(staff, None, top_left_scaled, scaling_factor)
            dewarp = dewarp_staff_image(cropped1, staff2, idx, debug)
            dewarped = dewarp.dewarp(cropped1)
            cropped2, top_left2 = crop_image_and_return_new_top(dewarped, *region_step2)
            cleaned = remove_black_contours_at_edges_of_image(cropped2, staff2.average_unit_size)
            canvas_image = center_image_on_canvas(cleaned, image_dimensions)
            for name, img in [('resized', resized), ('crop1', cropped1), ('dewarped', dewarped), ('crop2', cropped2), ('cleaned', cleaned)]:
                save(d, idx, name, img)
            print(f'p{pg:02d} s{idx:02d} region_raw={region.tolist()} canvas={image_dimensions.tolist()} scaling={scaling_factor:.6f} '
                  f'scaled_region={scaled_region.tolist()} region_step1={region_step1.tolist()} top_left1={list(map(float,top_left))} '
                  f'crop1={cropped1.shape[1]}x{cropped1.shape[0]} top_left1_scaled={list(map(float,top_left_scaled))} '
                  f'dewarped={dewarped.shape[1]}x{dewarped.shape[0]} region_step2={region_step2.tolist()} top_left2={list(map(float,top_left2))} '
                  f'crop2={cropped2.shape[1]}x{cropped2.shape[0]} cleaned={cleaned.shape[1]}x{cleaned.shape[0]} '
                  f'triangles={0 if dewarp.tform.triangulation.simplices is None else len(dewarp.tform.triangulation.simplices)}', flush=True)
            idx += 1
