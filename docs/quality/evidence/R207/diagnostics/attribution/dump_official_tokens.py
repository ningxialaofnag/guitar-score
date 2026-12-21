from pathlib import Path
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
from homr.transformer.configs import Config
from homr.staff_parsing import parse_staffs

out = Path('/tmp/r207-official-cpu/tokens')
out.mkdir(parents=True, exist_ok=True)
cfg = ProcessingConfig(False, False, False, False, -1, False, False, False, False)
for i in range(1, 11):
    path = f'/tmp/gs-quality/sueno/pages/p{i:02d}.png'
    multi, image, debug, title_future, nst, mapping = detect_staffs_in_image(path, cfg)
    multi = repair_systems(debug, multi)
    tc = Config(); tc.use_gpu_inference = False; tc.use_coreml_encoder = False
    voices = parse_staffs(debug, multi, image, selected_staff=-1, config=tc, page_to_input_image=mapping)
    p = out / f'p{i:02d}.tsv'
    with p.open('w') as f:
        for vi, voice in enumerate(voices):
            f.write(f'VOICE {vi}\n')
            for s in voice:
                f.write('\t'.join([str(x) if x is not None else 'None' for x in [s.rhythm,s.pitch,s.lift,s.articulation,s.slur,s.position]]) + '\n')
    print(i, 'voices', len(voices), 'tokens', [len(v) for v in voices], flush=True)
