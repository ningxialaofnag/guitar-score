from pathlib import Path
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
out=Path('/tmp/r207-analysis/official-staffs'); out.mkdir(exist_ok=True)
cfg=ProcessingConfig(False,False,False,False,-1,False,False,False,False)
for i in range(1,11):
    multi,image,debug,tf,ns,mapping=detect_staffs_in_image(f'/tmp/gs-quality/sueno/pages/p{i:02d}.png',cfg)
    print('BEFORE',i,ns,len(multi),[len(r.staffs) for r in multi],flush=True)
    multi=repair_systems(debug,multi)
    with (out/f'p{i:02d}.txt').open('w') as f:
        f.write(f'{ns} {len(multi)} {[len(r.staffs) for r in multi]}\n')
        for si,st in enumerate([s for r in multi for s in r.staffs]):
            f.write(f'STAFF {si} grid={len(st.grid)} minx={st.min_x} maxx={st.max_x} miny={st.min_y} maxy={st.max_y} unit={st.average_unit_size}\n')
            for p in st.grid:
                f.write(f'P {p.x} '+ ' '.join(str(y) for y in p.y) + f' {p.angle}\n')
    print('AFTER',i,len(multi),[len(r.staffs) for r in multi],flush=True)
