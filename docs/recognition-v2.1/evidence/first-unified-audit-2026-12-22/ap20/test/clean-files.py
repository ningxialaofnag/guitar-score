#!/usr/bin/env python3
import json, os, sys
p=sys.argv[1]
b=json.load(open('/private/tmp/ap20-files-before.json'))
root=set(x for x in b['root'] if x!='.Trash')
trash=set(b['trash'])
removed=[]
for n in os.listdir(p):
    fp=os.path.join(p,n)
    if os.path.isfile(fp) and n not in root:
        os.remove(fp); removed.append('root:'+n)
tp=os.path.join(p,'.Trash')
if os.path.isdir(tp):
    for n in os.listdir(tp):
        fp=os.path.join(tp,n)
        if os.path.isfile(fp) and n not in trash:
            os.remove(fp); removed.append('trash:'+n)
print('REMOVED',len(removed),removed)
print('ROOT',sorted(x for x in os.listdir(p) if x!='.Trash'))
print('TRASH',sorted(os.listdir(tp)) if os.path.isdir(tp) else [])
