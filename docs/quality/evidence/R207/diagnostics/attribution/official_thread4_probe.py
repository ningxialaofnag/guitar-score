import os, sys
import onnxruntime as ort
Orig=ort.InferenceSession
class Patched:
    def __new__(cls, path_or_bytes, sess_options=None, providers=None, provider_options=None, **kwargs):
        if sess_options is None: sess_options=ort.SessionOptions()
        sess_options.intra_op_num_threads=4
        return Orig(path_or_bytes, sess_options=sess_options, providers=providers, provider_options=provider_options, **kwargs)
ort.InferenceSession=Patched
from homr.main import ProcessingConfig, detect_staffs_in_image
from homr.system_repair import repair_systems
from homr.transformer.configs import Config
from homr.staff_parsing import parse_staffs
path='/tmp/gs-quality/sueno/pages/p02.png'
cfg=ProcessingConfig(False,False,False,False,-1,False,False,False,False)
multi,image,debug,tf,n,mapping=detect_staffs_in_image(path,cfg)
multi=repair_systems(debug,multi)
tc=Config(); tc.use_gpu_inference=False; tc.use_coreml_encoder=False
voices=parse_staffs(debug,multi,image,selected_staff=-1,config=tc,page_to_input_image=mapping)
out=os.environ.get('TOK_OUT','/tmp/r207-analysis/official-thread4-p02.tokens.tsv')
with open(out,'w') as f:
 for vi,v in enumerate(voices):
  f.write(f'VOICE {vi}\n')
  for s in v: f.write('\t'.join([str(x) if x is not None else 'None' for x in [s.rhythm,s.pitch,s.lift,s.articulation,s.slur,s.position]])+'\n')
print('tokens',[len(v) for v in voices])
