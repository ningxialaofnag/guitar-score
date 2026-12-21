import numpy as np
from homr import color_adjust
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
from homr.transformer.configs import Config
from homr.staff_parsing import parse_staffs
g=np.fromfile('/tmp/r207-analysis/kotlin-clahe/p02.kotlin_clahe.gray',dtype=np.uint8).reshape(2716,1920)
orig=color_adjust.apply_clahe
color_adjust.apply_clahe=lambda img: g
try:
 path='/tmp/gs-quality/sueno/pages/p02.png'
 cfg=ProcessingConfig(False,False,False,False,-1,False,False,False,False)
 multi,image,debug,tf,n,mapping=detect_staffs_in_image(path,cfg)
 multi=repair_systems(debug,multi)
 tc=Config(); tc.use_gpu_inference=False; tc.use_coreml_encoder=False
 voices=parse_staffs(debug,multi,image,selected_staff=-1,config=tc,page_to_input_image=mapping)
 with open('/tmp/r207-analysis/official-with-kotlin-clahe-p02.tokens.tsv','w') as f:
  for vi,v in enumerate(voices):
   f.write(f'VOICE {vi}\n')
   for s in v: f.write('\t'.join([str(x) if x is not None else 'None' for x in [s.rhythm,s.pitch,s.lift,s.articulation,s.slur,s.position]])+'\n')
 print('staffs',n,'tokens',[len(v) for v in voices])
finally:
 color_adjust.apply_clahe=orig
