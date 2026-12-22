import sys,json,glob,math,collections,difflib
sys.path.insert(0,'/tmp/route-tab');import ensemble as E
from PIL import Image
import numpy as np
base=E.T.base
def adj_center(im,x0,y0,x1,y1,thr=0.3):
 h,w=im.shape;xa=max(0,int(math.floor(x0)));xb=min(w-1,int(math.ceil(x1)));width=xb-xa+1;vals=[];ws=[]
 for y in range(max(0,int(y0)-2),min(h-1,int(y1)+3)):
  l=im[y,max(0,xa-9):max(0,xa-2)];r=im[y,min(w-1,xb+3):min(w-1,xb+10)]
  ext=(len(l)>=2 and (l<150).sum()>=2) or (len(r)>=2 and (r<150).sum()>=2)
  if ext:continue
  row=im[y,xa:xb+1];cnt=int((row<150).sum())
  if cnt<max(2,thr*width):continue
  vals.append(y);ws.append(max(1,cnt-1))
 if not vals:return (y0+y1)/2
 return float(np.average(vals,weights=ws))
def compute():
 E.load_all(); out={}
 for pn in range(1,16):
  for sx in E.T.meta[str(pn)]:
   s=sx['sys'];st=sx['staff_top']-sx['top'];sb=sx['staff_bottom']-sx['top'];sp=(sb-st)/4
   im=np.array(Image.open(f'{base}/page-{pn:02d}-sys{s}.png').convert('L'))
   d=json.load(open(glob.glob(f'{base}/page-{pn:02d}-sys{s}.dets_v7_*.json')[0]))
   for a in E.M[(pn,s)]['arr']:
    x0,y0,x1,y1=d[a['id']]['xyxy'];c=adj_center(im,x0,y0,x1,y1);a['C']=E.T.pitch_from_pos(round((sb-c)/(sp/2)))
 return E.M
def seq_from(M,pn,s,chooser):
 arr=M[(pn,s)]['arr']; ar=[]
 for a in arr:
  x=dict(a);x['X']=chooser(a);ar.append(x)
 return E.group_seq(ar,'X',M[(pn,s)]['sp'])[0]
def score_chooser(M,chooser):
 pages={str(p):[] for p in range(1,16)}
 for pn in range(1,16):
  for sx in E.T.meta[str(pn)]:
   pages[str(pn)]+=seq_from(M,pn,sx['sys'],chooser)
 return E.report('',pages)
if __name__=='__main__':
 M=compute()
 choices={
 'base_maj3':lambda a:collections.Counter([v for v in [a['G'],a['A'],a['R'],a['T']] if v]).most_common(1)[0][0],
 'maj_G_R_T_C':lambda a:collections.Counter([v for v in [a['G'],a['R'],a['T'],a['C']] if v]).most_common(1)[0][0],
 'median_G_R_T_C':lambda a:sorted([v for v in [a['G'],a['R'],a['T'],a['C']] if v])[1],
 'C':lambda a:a['C'],
 'maj_GRC':lambda a:collections.Counter([v for v in [a['G'],a['R'],a['C']] if v]).most_common(1)[0][0],
 'T_then_C':lambda a:a['T'] or a['C'],
 }
 for n,ch in choices.items():
  print(n,end=' ');r=score_chooser(M,ch)
