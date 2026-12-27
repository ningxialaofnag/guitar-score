#!/usr/bin/env python3
"""R213 adjacent-page preprocessing, retained from the frozen 600dpi run.

input-raw.png -> deskew -> score-only crop -> normalize -> system/tile crops.
Repository paths are the defaults; the algorithm is the one used for the
frozen p02/p03 inputs of the observation-first adjacent-page probe.
"""
import argparse, hashlib, json
from pathlib import Path
import cv2
import numpy as np

def sha(p):
    h=hashlib.sha256()
    with open(p,'rb') as f:
        for c in iter(lambda:f.read(1<<20),b''): h.update(c)
    return h.hexdigest()

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument('--page',required=True,choices=[f'p{i:02d}' for i in range(2, 11)])
    root=Path(__file__).resolve().parents[3]
    ap.add_argument('--runs-dir',type=Path,default=root/'docs/quality/evidence/R213/runs')
    args=ap.parse_args()
    BASE=Path(args.runs_dir); page=args.page
    SRC=BASE/page/'input-raw.png'; OUT=BASE/page/'preprocess'
    OUT.mkdir(parents=True, exist_ok=True)
    im=cv2.imread(str(SRC), cv2.IMREAD_GRAYSCALE)
    if im is None: raise SystemExit('missing '+str(SRC))
    H,W=im.shape
    # Deskew from horizontal projection of dark ink across the score region.
    scale=0.25
    small=cv2.resize(im,(int(W*scale),int(H*scale)),interpolation=cv2.INTER_AREA)
    b=(small<180).astype(np.float32)
    roi=b[int(120):int(1600)]
    best_score=None; best_angle=0.0
    for a in np.linspace(-0.6,0.6,97):
        h,w=roi.shape; M=cv2.getRotationMatrix2D((w/2,h/2),float(a),1.0)
        r=cv2.warpAffine(roi,M,(w,h),flags=cv2.INTER_NEAREST,borderValue=0)
        score=float(np.sum(r.sum(axis=1)**2))
        if best_score is None or score>best_score: best_score=score; best_angle=float(a)
    for a in np.linspace(best_angle-0.03,best_angle+0.03,13):
        h,w=roi.shape; M=cv2.getRotationMatrix2D((w/2,h/2),float(a),1.0)
        r=cv2.warpAffine(roi,M,(w,h),flags=cv2.INTER_NEAREST,borderValue=0)
        score=float(np.sum(r.sum(axis=1)**2))
        if score>best_score: best_score=score; best_angle=float(a)
    M=cv2.getRotationMatrix2D((W/2,H/2),best_angle,1.0)
    warped=cv2.warpAffine(im,M,(W,H),flags=cv2.INTER_LINEAR,borderValue=255)
    cv2.imwrite(str(OUT/f'{page}-600-deskewed.png'),warped)
    # Crop score ink only, excluding page footer number and top blank/annotations outside.
    y_lo,y_hi=200,6400
    roi0=warped[y_lo:y_hi]
    ink=(roi0<180).astype(np.uint8)
    ys,xs=np.where(ink)
    if not len(xs): raise SystemExit('no score ink found')
    pad=40
    x0=max(0,int(xs.min())-pad); x1=min(W,int(xs.max())+pad+1)
    y0=max(y_lo,int(ys.min())+y_lo-pad-20); y1=min(H,int(ys.max())+y_lo+pad)
    crop=warped[y0:y1,x0:x1]
    bg=cv2.GaussianBlur(crop,(0,0),sigmaX=70,sigmaY=70)
    flat=cv2.divide(crop,bg,scale=255)
    lo=np.percentile(flat,0.2); hi=np.percentile(flat,99.8)
    gray=np.clip((flat.astype(np.float32)-lo)*255.0/max(1.0,hi-lo),0,255).astype(np.uint8)
    cv2.imwrite(str(OUT/'score-clean-gray.png'),gray)
    binary=cv2.adaptiveThreshold(gray,255,cv2.ADAPTIVE_THRESH_GAUSSIAN_C,cv2.THRESH_BINARY,41,12)
    cv2.imwrite(str(OUT/'score-clean-binary.png'),binary)
    # Fine bands of ink rows; large gaps separate systems. Keep long runs.
    bw=(gray<180).astype(np.uint8)
    row=(bw.sum(axis=1)>=2)
    runs=[]; s=None; last=None
    for i,v in enumerate(row):
        if v:
            if s is None: s=i
            last=i
        elif s is not None and i-last>12:
            runs.append([int(s),int(last)]); s=None
    if s is not None: runs.append([int(s),int(last)])
    print('raw bands:',runs)
    major=[r for r in runs if r[1]-r[0]+1>=160]
    print('major bands:',major)
    if len(major)!=6:
        raise SystemExit(f'expected 6 major systems, got {len(major)}: {major}')
    final=[]
    for i,(a,b) in enumerate(major):
        top=0 if i==0 else (major[i-1][1]+a)//2
        bot=gray.shape[0]-1 if i==len(major)-1 else (b+major[i+1][0])//2
        rr=[(ra,rb) for ra,rb in runs if ra>=top and rb<=bot]
        t=min(ra for ra,_ in rr); btm=max(rb for _,rb in rr)
        final.append([max(0,t-28),min(gray.shape[0]-1,btm+28)])
    meta={'source_page_600':str(SRC),'source_page_600_sha256':sha(SRC),'size_600':[W,H],
          'estimated_skew_deg_cv_positive_ccw':best_angle,'rotated_full':str(OUT/f'{page}-600-deskewed.png'),
          'score_bbox_in_rotated_600':[int(x0),int(y0),int(x1),int(y1)],'score_shape':[int(gray.shape[1]),int(gray.shape[0])],
          'background_lo_pct_0.2':float(lo),'background_hi_pct_99.8':float(hi),
          'major_bands':major,'systems':[],'derived_sha256':{}}
    for i,(a,b) in enumerate(final,1):
        sp=OUT/f'{page}-system-{i:02d}.png'
        cv2.imwrite(str(sp),gray[a:b+1,:])
        meta['systems'].append({'id':i,'y0_in_score':a,'y1_in_score':b,'height':b-a+1,'file':str(sp),'sha256':sha(sp)})
        w=gray.shape[1]
        for side,(cx0,cx1) in {'left':(0,int(w*0.58)),'right':(int(w*0.42),w)}.items():
            tp=OUT/f'{page}-system-{i:02d}-{side}.png'
            cv2.imwrite(str(tp),gray[a:b+1,cx0:cx1])
            meta['systems'][-1].setdefault('tiles',{})[side]={'file':str(tp),'x0':cx0,'x1':cx1,'sha256':sha(tp)}
    for f in ['score-clean-gray.png','score-clean-binary.png']:
        meta['derived_sha256'][f]=sha(OUT/f)
    (OUT/'preprocess-meta.json').write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps({k:v for k,v in meta.items() if k not in ('systems','derived_sha256')},ensure_ascii=False,indent=2))
    print([(s['id'],s['y0_in_score'],s['y1_in_score'],s['height']) for s in meta['systems']])
if __name__=='__main__': main()
