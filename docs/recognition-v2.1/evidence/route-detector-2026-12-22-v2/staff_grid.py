import cv2,numpy as np,math,json
letters='CDEFGAB'
def pitch_from_step(step):
 letters=['E','F','G','A','B','C','D'];idx=step;return letters[idx%7]+str(4+(idx+2)//7)
def staff_lines(im,st,sb):
 # find 5 staff lines near expected range: rows with long horizontal run count >0.7 width
 ink=(im<160).astype(np.uint8);h,w=im.shape
 cnt=cv2.morphologyEx(ink,cv2.MORPH_OPEN,np.ones((1,25),np.uint8)).sum(axis=1)
 ys=np.where(cnt>0.7*w)[0];groups=[]
 for y in ys:
  if groups and y-groups[-1][-1]<=1:groups[-1].append(int(y))
  else:groups.append([int(y)])
 # pick groups nearest st..sb (5)
 gs=[g for g in groups if st-8<=np.mean(g)<=sb+8]
 # choose 5 best closest to linear expected
 gs=sorted(gs,key=lambda g:abs(np.mean(g)-((st+sb)/2)))[:5]
 centers=sorted([float(np.mean(g)) for g in gs],reverse=True)
 return centers
def classify(im,cx,c,staff_centers,raw_pred=None,debug=False,require_both=True):
 # staff_centers bottom->top [E4,G4,B4,D5,F5]; derive scale
 if len(staff_centers)>=2:
  # linear fit centers vs even steps 0,2,4,6,8
  steps=np.arange(len(staff_centers))*2
  # y decreases with step
  A=np.vstack([np.ones(len(staff_centers)),steps]).T
  coef=np.linalg.lstsq(A,np.array(staff_centers),rcond=None)[0];yb,slope=coef # y=yb+slope*step slope<0
  sp2=-slope # per step
 else:
  yb=270;sp2=7.5
 halfw=15
 h,w=im.shape
 rows=[]
 for y in range(max(0,int(c-17)),min(h-1,int(c+17)+1)):
  l=im[y,max(0,int(cx-halfw-12)):max(0,int(cx-halfw-3))];r=im[y,min(w-1,int(cx+halfw+3)):min(w-1,int(cx+halfw+12))]
  ld=(len(l)>=3 and (l<150).sum()>=2); rd=(len(r)>=3 and (r<150).sum()>=2)
  if (ld and rd) if require_both else (ld or rd):rows.append(y)
 groups=[]
 for y in rows:
  if groups and y-groups[-1][-1]<=1:groups[-1].append(y)
  else:groups.append([y])
 lines=[] # (y, step_even)
 for g in groups:
  L=float(np.mean(g));raw=(yb-L)/sp2;even=2*int(round(raw/2))
  # only accept thin horizontal lines thickness <=8
  if len(g)<=6 and L>0: lines.append((L,even,len(g)))
 # candidate on a line?
 on=None
 for L,even,th in lines:
  if abs(c-L)<=4.0:
   if on is None or abs(c-L)<abs(c-on[0]):on=(L,even)
 if on is not None:
  if debug:return (on[1],lines)
  return on[1]
 # candidate is space: find adjacent line steps above/below
 below=[(L,s) for L,s,th in lines if L>c and 1<(L-c)<12];above=[(L,s) for L,s,th in lines if L<c and 1<(c-L)<12]
 if below and above:
  lo=min(below,key=lambda t:t[0]-c)[1];hi=min(above,key=lambda t:c-t[0])[1]
  if lo==hi: pass
  elif abs(lo-hi)==2: 
   if debug:return ((lo+hi)//2,lines)
   return (lo+hi)//2
 # fallback use c relative regression
 val=round((yb-c)/sp2)
 if debug:return (val,lines)
 return val
if __name__=='__main__':
 import sys,glob,difflib
 sys.path.insert(0,'/tmp/route-tab');import ensemble as E
 base=E.T.base;truth=json.load(open('/Users/kevin/Documents/musvit-eval/out/readers/p13.json'))['systems'][1]['notes']
 pn,s=13,2;im=cv2.imread(f'{base}/page-{pn:02d}-sys{s}.png',0);sx=next(x for x in E.T.meta[str(pn)] if x['sys']==s);st=sx['staff_top']-sx['top'];sb=sx['staff_bottom']-sx['top'];sp=(sb-st)/4;gm=json.load(open('ms4096/page-13-sys2.json'))
 sc=staff_lines(im,st-10,sb+10);print('staff centers',sc,'meta',st,sb)
 arr=[]
 for x in gm:
  if not x['cls'].startswith('note_'):continue
  x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2;cy=(y0+y1)/2
  if not(st-8*sp<=cy<=sb+6*sp):continue
  step,lines=classify(im,cx,cy,sc,debug=True);arr.append(dict(x=cx,y=cy,p=pitch_from_step(step),lines=len(lines)))
 seq,_=E.group_seq(arr,'p',sp);print(len(seq),' '.join(seq));print(' '.join(truth));print('match',sum(b.size for b in difflib.SequenceMatcher(None,truth,seq,autojunk=False).get_matching_blocks()))
    #print(cx,cy,step,pitch_from_step(step),lines)
