import sys,json,glob,math,re,collections
sys.path.insert(0,'/tmp/route-tab');import pitch_improvements as P, ensemble as E

def detect_acc(base1):
 # unique sharp signs near staff with confidence>=0.5
 out=[]
 for pn in range(1,16):
  for sx in E.T.meta[str(pn)]:
   s=sx['sys'];st=sx['staff_top']-sx['top'];sb=sx['staff_bottom']-sx['top'];sp=(sb-st)/4
   raw=json.load(open(glob.glob(f'{base1}/page-{pn:02d}-sys{s}.dets_v7_*.json')[0]))
   accs=[]
   for x in raw:
    if x['cls']!='accid_sharp' or x['conf']<0.5:continue
    x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2;cy=(y0+y1)/2
    if not(st-6*sp<=cy<=sb+6*sp):continue
    if any(abs(cx-a['x'])<8 and abs(cy-a['y'])<10 for a in accs):continue
    accs.append({'x':cx,'y':cy,'pitch':E.T.pitch_from_pos(round((sb-cy)/(sp/2))),'conf':x['conf']})
   bars=[]
   for x in raw:
    if x['cls'].startswith('barLine') or x['cls']=='barLine':
     x0,y0,x1,y1=x['xyxy'];cx=(x0+x1)/2
     if y1-y0>20 and not any(abs(cx-b)<3 for b in bars):bars.append(cx)
   # add dbl etc
   bars=sorted(bars)
   out.append((pn,s,accs,bars))
 return out
def extract_pitch_letter_oct(p):
 m=re.match(r'^([A-G])([#b]?)(-?\d+)$',p);return (m.group(1)+m.group(3)) if m else p
def apply_acc(M,chooser,accdata,mode='letter',verbose=False):
 # shallow copy per system
 res={};changes=[]
 for (pn,s,accs,bars) in accdata:
  arr=[]
  m=M[(pn,s)]
  for a in m['arr']:
   aa=dict(a);aa['X']=chooser(a);arr.append(aa)
  sp=m['sp']
  for ac in accs:
   # find next barline after ac
   b=[x for x in bars if x>ac['x']+2]; b=b[0] if b else 1e9
   # apply to candidates in [x,b) with same staff pitch letter/oct
   for a in arr:
    if a['x']<=ac['x']-2 or a['x']>=b:continue
    nat=a['X'];mine=extract_pitch_letter_oct(nat);target=extract_pitch_letter_oct(ac['pitch'])
    if nat.endswith('#') or nat.endswith('b'):continue
    ok=(mine==target) if mode=='letter' else (mine[:-1]==target[:-1] and target[1] in mine)
    if ok:
     a['X']=nat[:-1]+'#'+nat[-1];changes.append((pn,s,round(a['x']),nat,ac['pitch']))
  res[(pn,s)]=arr
 return res,changes
if __name__=='__main__':
 M=P.compute();acc=detect_acc(E.T.base);print('detected signs',[(p,s,len(a)) for p,s,a,b in acc if a])
 for name,ch in [('base',lambda a:collections.Counter([v for v in [a['G'],a['A'],a['R'],a['T']] if v]).most_common(1)[0][0]),('majGRTC',lambda a:collections.Counter([v for v in [a['G'],a['R'],a['T'],a['C']] if v]).most_common(1)[0][0])]:
  for mode in ['letter']:
   res,chg=apply_acc(M,ch,acc,mode);pages={str(p):[] for p in range(1,16)}
   for pn in range(1,16):
    for sx in E.T.meta[str(pn)]:
     s=sx['sys'];pages[str(pn)]+=E.group_seq(res[(pn,s)],'X',M[(pn,s)]['sp'])[0]
   print('\n',name,mode,'changes',len(chg));E.report(name,pages,True)
