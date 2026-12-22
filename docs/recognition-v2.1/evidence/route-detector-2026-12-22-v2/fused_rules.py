import sys,json,collections,difflib,copy
sys.path.insert(0,'/tmp/route-tab');import ensemble as E, accidental_layer as A
C=json.load(open('/tmp/route-tab/candidates.json'))
truthsys={pn:[s['notes'] for s in json.load(open(f'/Users/kevin/Documents/musvit-eval/out/readers/p{pn:02d}.json'))['systems']] for pn in range(1,16)}
acc_by_sys={(p,s):(ac,bars) for p,s,ac,bars in A.detect_acc(E.T.base)}
def base_pitch_rule(a,top,bot,sp):
 maj2=collections.Counter([a.get(k) for k in ['G','R','T','C'] if a.get(k)]).most_common(1)[0][0]
 if a['y']<top-sp*0.5 or a['y']>bot+sp*0.5:return a['S']
 return maj2
def build_variant(sources=('base',),base_rule=True,dy=5,dx=9,acc=True):
 out={}
 for key,v in C.items():
  pn,s=v['pn'],v['s'];arr=[];top=v['staff_centers'][-1];bot=v['staff_centers'][0];sp=v['sp']
  if 'base' in sources:
   for a in v['base']:
    b=dict(a);b['X']=base_pitch_rule(b,top,bot,sp) if base_rule else b['S'];arr.append(b)
  for src in ['hi','morph']:
   if src not in sources:continue
   for a in v[src]:
    if any(abs(a['x']-b['x'])<=dx and abs(a['y']-b['y'])<=dy for b in arr):continue
    b=dict(a);b['X']=b['S'];arr.append(b)
  if acc:
   ac,bars=acc_by_sys[(pn,s)]
   for sign in ac:
    bs=[x for x in bars if x>sign['x']+2];border=bs[0] if bs else 1e9;target=A.extract_pitch_letter_oct(sign['pitch'])
    for a in arr:
     if a['x']<=sign['x']-2 or a['x']>=border:continue
     nat=a['X'];mine=A.extract_pitch_letter_oct(nat)
     if nat.endswith('#') or nat.endswith('b'):continue
     if mine==target:a['X']=nat[:-1]+'#'+nat[-1]
  out[(pn,s)]=dict(seq=E.group_seq(arr,'X',sp)[0],arr=arr,top=top,bot=bot,sp=sp)
 return out
def mm(t,p):return sum(b.size for b in difflib.SequenceMatcher(None,t,p,autojunk=False).get_matching_blocks())
if __name__=='__main__':
 for src in [('base',),('base','hi'),('base','hi','morph'),('base','morph'),('hi','morph')]:
  V=build_variant(src);pages={str(p):[] for p in range(1,16)}
  for (pn,s),x in V.items():pages[str(pn)]+=x['seq']
  print(src);E.report('',pages)
