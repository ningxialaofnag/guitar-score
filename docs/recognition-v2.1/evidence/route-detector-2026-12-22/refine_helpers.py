import json,glob,difflib,math
from PIL import Image
import numpy as np
exec(open('/tmp/route-tab/try_detectors.py').read().replace("if __name__=='__main__': run(verbose=True)",""))
def refined_cy(im,x0,y0,x1,y1):
    h,w=im.shape
    xa=max(0,int(math.floor(x0))-2); xb=min(w,int(math.ceil(x1))+2)
    ya=max(0,int(math.floor(y0))-2); yb=min(h,int(math.ceil(y1))+2)
    vals=[];weights=[]
    for y in range(ya,yb+1):
        # horizontal long line extends beyond bbox on either side
        left=im[y,max(0,int(math.floor(x0))-6):max(0,int(math.floor(x0))-1)]
        right=im[y,min(w,int(math.ceil(x1))+1):min(w,int(math.ceil(x1))+6)]
        ext=(left<128).sum()>=2 or (right<128).sum()>=2
        if ext: continue
        row=im[y,xa:xb].astype(np.float64)
        dark=(row<150)
        if dark.sum()<2: continue
        weight=(255-row)*dark
        vals.append(y);weights.append(weight.sum())
    if not vals: return (y0+y1)/2
    return float(np.average(vals,weights=weights))
def collect(large=20,vtol=1.5,small=4,refine=True,verbose=False):
 pages={str(p):[] for p in range(1,16)}; bysys={}; centers={}
 for pn in range(1,16):
  for sys in meta[str(pn)]:
   s=sys['sys'];top=sys['top'];st=sys['staff_top']-top;sb=sys['staff_bottom']-top;sp=(sb-st)/4
   name=f'page-{pn:02d}-sys{s}';d=json.load(open(glob.glob(f'{base}/{name}.dets_v7_*.json')[0]));im=np.array(Image.open(f'{base}/{name}.png').convert('L'))
   arr=[]
   for idx,x in enumerate(d):
    if not x['cls'].startswith('note_'):continue
    x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2; cy=(y0+y1)/2
    if not(st-8*sp<=cy<=sb+6*sp):continue
    if refine: cy=refined_cy(im,x0,y0,x1,y1)
    p=pitch_from_pos(round((sb-cy)/(sp/2)))
    arr.append({'x':cx,'y':cy,'p':p,'cls':x['cls'],'conf':x['conf'],'rawy':(y0+y1)/2,'idx':idx})
   arr.sort(key=lambda t:(t['x'],t['y']))
   n=len(arr);parent=list(range(n))
   def find(i):
    while parent[i]!=i:
     parent[i]=parent[parent[i]];i=parent[i]
    return i
   for i in range(n):
    for j in range(i+1,n):
     a,b=arr[i],arr[j];dx=abs(a['x']-b['x']);dy=abs(a['y']-b['y'])
     if dx<=small or (dx<=large and dy<=vtol*sp):
      ri,rj=find(i),find(j)
      if ri!=rj:parent[rj]=ri
   gr={}
   for i,a in enumerate(arr):gr.setdefault(find(i),[]).append(a)
   groups=sorted(gr.values(),key=lambda g:min(a['x'] for a in g))
   seq=[]
   for g in groups: seq += [a['p'] for a in sorted(g,key=lambda a:(a['y'],a['x']))]
   pages[str(pn)]+=seq; bysys[(pn,s)]=seq; centers[(pn,s)]=arr
 return pages,bysys,centers
def score(pages):
 T=sum(len(truth[str(i)]) for i in range(1,16));P=0;M=0
 for pn in range(1,16):
  t=truth[str(pn)];p=pages[str(pn)];m=sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks());M+=m;P+=len(p)
 return M/T,M/P
if __name__=='__main__':
 for refine in [False,True]:
  pages,bs,cs=collect(20,1.5,4,refine);print('refine',refine,score(pages))
  for pn in range(1,16):
   t=truth[str(pn)];p=pages[str(pn)];m=sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks());print(f'p{pn:02d} T{len(t):3} P{len(p):3} M{m:3} rec{m/len(t):.1%} prec{m/len(p):.1%}')

def refined_extent(im,x0,y0,x1,y1,return_rows=False):
    h,w=im.shape
    xa=max(0,int(math.floor(x0))-2); xb=min(w,int(math.ceil(x1))+2)
    ya=max(0,int(math.floor(y0))-2); yb=min(h,int(math.ceil(y1))+2)
    vals=[]
    for y in range(ya,yb+1):
        left=im[y,max(0,int(math.floor(x0))-6):max(0,int(math.floor(x0))-1)]
        right=im[y,min(w,int(math.ceil(x1))+1):min(w,int(math.ceil(x1))+6)]
        ext=(left<128).sum()>=2 or (right<128).sum()>=2
        if ext: continue
        row=im[y,xa:xb]
        dark=(row<150)
        if dark.sum()<2: continue
        vals.append(y)
    if return_rows: return vals
    if not vals: return (y0+y1)/2
    return (min(vals)+max(vals))/2
