import sys,json,glob,math,cv2,numpy as np,collections
sys.path.insert(0,'/tmp/route-tab');import ensemble as E, staff_grid as G, pitch_improvements as P
M=P.compute();base=E.T.base
out={}
for pn in range(1,16):
 for sx in E.T.meta[str(pn)]:
  s=sx['sys'];st=sx['staff_top']-sx['top'];sb=sx['staff_bottom']-sx['top'];sp=(sb-st)/4
  im=cv2.imread(f'{base}/page-{pn:02d}-sys{s}.png',0);sc=G.staff_lines(im,st-10,sb+10);raw=json.load(open(glob.glob(f'{base}/page-{pn:02d}-sys{s}.dets_v7_*.json')[0]))
  basec=[]
  for a in E.M[(pn,s)]['arr']:
   b=raw[a['id']]['xyxy'];x0,y0,x1,y1=b;cx=(x0+x1)/2;cy=(y0+y1)/2
   sg=G.pitch_from_step(G.classify(im,cx,cy,sc))
   overs={}
   if cy>sb+sp*.5:
    so=G.pitch_from_step(G.classify(im,cx,cy,sc,require_both=False))
    if so!=sg and a['C']==so:sg=so;overs={'S_or':so,'fallback':'both-sides missed; one-sided agrees with pixel centroid C'}
   basec.append(dict(x=cx,y=cy,S=sg,G=a['G'],A=a['A'],R=a['R'],T=a['T'],C=a['C'],conf=a['conf'],cls=a['cls'],src='base',id=a['id'],bbox=[x0,y0,x1,y1],**overs))
  hic=[]
  for idx,x in enumerate(json.load(open(f'ms4096/page-{pn:02d}-sys{s}.json'))):
   if not x['cls'].startswith('note_'):continue
   x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2;cy=(y0+y1)/2
   if not(st-8*sp<=cy<=sb+6*sp):continue
   sg=G.pitch_from_step(G.classify(im,cx,cy,sc))
   hic.append(dict(x=cx,y=cy,S=sg,conf=x['conf'],cls=x['cls'],src='hi',id=idx,bbox=[x0,y0,x1,y1]))
  inc=(im<160).astype(np.uint8);ms=[]
  for kh in [5,7]:
   op=cv2.morphologyEx(inc,cv2.MORPH_OPEN,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(9,kh)));n,lab,stats,cent=cv2.connectedComponentsWithStats(op,8)
   for i in range(1,n):
    x,y,w,h,area=map(int,stats[i]);cx,cy=cent[i]
    if not(15<=w<=42 and 8<=h<=24 and area>=110 and st-10*sp<=cy<=sb+6*sp and cx>=90):continue
    if any(abs(cx-m['x'])<6 and abs(cy-m['y'])<6 for m in ms):continue
    sg=G.pitch_from_step(G.classify(im,cx,cy,sc))
    ms.append(dict(x=float(cx),y=float(cy),S=sg,conf=None,cls='morph',src='morph',id=f'{i}',bbox=[x,y,x+w,y+h],w=w,h=h,area=area,fill=round(area/(w*h),2)))
  out[f'{pn}-{s}']=dict(pn=pn,s=s,st=st,sb=sb,sp=sp,staff_centers=sc,base=basec,hi=hic,morph=ms)
json.dump(out,open('/tmp/route-tab/candidates.json','w'))
print('done',len(out),'base',sum(len(v['base']) for v in out.values()),'hi',sum(len(v['hi']) for v in out.values()),'morph',sum(len(v['morph']) for v in out.values()))
