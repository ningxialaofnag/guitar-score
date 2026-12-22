#!/usr/bin/env python3
import base64, hashlib, sys
from collections import Counter
from pathlib import Path

bk = Path(sys.argv[1])
docs = Path(sys.argv[2])
raw = bk.read_bytes().splitlines()
assert raw[0] == b'GSBK1', raw[0]
records=[]
counts=Counter()
for line in raw[1:]:
    p=line.split(b' ')
    counts[p[0].decode()] += 1
    records.append((p[0].decode(), p[1:]))

def dec(x): return base64.b64decode(x)
proof_mismatch=[]; proof_total=0; proof_n=0
scores_bad=[]; orig_bad=[]
for kind, p in records:
    if kind=='PROOFREADPAGE':
        oid=dec(p[0]).decode(); page=int(p[1]); data=dec(p[2]); proof_n+=1; proof_total+=len(data)
        fp=docs/'Library'/f'rqp-{oid}-{page}.musicxml'
        if not fp.exists() or fp.read_bytes()!=data: proof_mismatch.append(str(fp.name))
    elif kind=='SCORE':
        sid=dec(p[0]).decode(); data=dec(p[1])
        fp=docs/'Library'/f'{sid}.musicxml'
        if not fp.exists() or fp.read_bytes()!=data: scores_bad.append(str(fp.name))
    elif kind=='ORIGINAL':
        oid=dec(p[0]).decode(); fn=dec(p[1]).decode(); data=dec(p[2])
        fp=docs/'Originals'/f'{oid}__{fn}'
        if not fp.exists() or fp.read_bytes()!=data: orig_bad.append(str(fp.name))
print('GSBK_BYTES',bk.stat().st_size,'SHA256',hashlib.sha256(bk.read_bytes()).hexdigest())
print('COUNTS',dict(counts),'TOTAL',sum(counts.values()))
print('PROOF',proof_n,'BYTES',proof_total,'MISMATCH',len(proof_mismatch),proof_mismatch[:5])
print('SCORES',counts['SCORE'],'MISMATCH',len(scores_bad),scores_bad[:5])
print('ORIGINALS',counts['ORIGINAL'],'MISMATCH',len(orig_bad),orig_bad[:5])
print('PROOF_FILES',len(list((docs/'Library').glob('rqp-*.musicxml'))))
for fn in ['rqp-b15f712395e99ca5-4.musicxml','rqp-d21882ef9a71ff81-0.musicxml']:
    fp=docs/'Library'/fn
    if fp.exists():
        b=fp.read_bytes(); print('KEYPAGE',fn,len(b),hashlib.sha256(b).hexdigest())
print('LIBRARY_FILES',len([x for x in (docs/'Library').rglob('*') if x.is_file()]))
print('DOC_FILES',len([x for x in docs.rglob('*') if x.is_file()]))
