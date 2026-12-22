import sys,time,json,os,glob
sys.path.insert(0,'/Users/kevin/Documents/musvit-eval/copisteria/src')
import cv2
from copisteria.detect import Detector,imgsz_for
from copisteria.paths import detector
base='/Users/kevin/Documents/musvit-eval/out/systems-input';meta=json.load(open(base+'/meta.json'))
from PIL import Image
t0=time.perf_counter();det=Detector();load_s=time.perf_counter()-t0
print('MODEL_LOAD_S',round(load_s,3),flush=True)
out={'model_load_seconds':round(load_s,3),'pages':{},'warm':True}
# warmup once small
im=Image.open(base+'/page-01-sys1.png');arr,s=det.prepare(im,1024);_=det.run_array(arr,s,conf=0.02)
for pn in range(1,16):
 if len(sys.argv)>1 and str(pn) not in sys.argv[1:]:continue
 tp=time.perf_counter();rows=[]
 for sx in meta[str(pn)]:
  s=sx['sys'];st=sx['staff_top']-sx['top'];sb=sx['staff_bottom']-sx['top'];sp=(sb-st)/4;im=Image.open(f'{base}/page-{pn:02d}-sys{s}.png')
  imsz=imgsz_for(sp,max(im.size));ts=time.perf_counter();arr,sc=det.prepare(im,imsz);tp1=time.perf_counter();a=det.run_array(arr,sc,conf=0.05);mid=time.perf_counter();arr2,sc2=det.prepare(im,4096);tp2=time.perf_counter();b=det.run_array(arr2,sc2,conf=0.02);te=time.perf_counter()
  rows.append({'sys':s,'adaptive_imgsz':imsz,'prep_adaptive_s':round(tp1-ts,3),'detect_adaptive_s':round(mid-tp1,3),'prep_hi_s':round(tp2-mid,3),'detect_hi_s':round(te-tp2,3),'total_s':round(te-ts,3),'n_adaptive':len(a),'n_hi':len(b)})
  print(f'p{pn}s{s} imgsz{imsz} total{te-ts:.2f}s n={len(a)}/{len(b)}',flush=True)
 sec=time.perf_counter()-tp;out['pages'][str(pn)]={'seconds':round(sec,3),'systems':rows};print('PAGE',pn,'SEC',round(sec,2),flush=True)
json.dump(out,open('/tmp/route-tab/timing.json','w'),indent=1)
