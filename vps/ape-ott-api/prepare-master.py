#!/usr/bin/env python3
"""Generate the private integration master without changing any homologated profile."""
import argparse, hashlib, json, os
from pathlib import Path

PROFILES = {f'P{i}{suffix}' for i in range(6) for suffix in ('','.5')}

def digest(data):
    return hashlib.sha256(data).hexdigest()

def canonical(doc):
    return json.dumps(doc, sort_keys=True, separators=(',', ':'), ensure_ascii=False, allow_nan=False).encode('utf-8')

def prepare(source, target):
    raw=source.read_bytes(); doc=json.loads(raw); meta=doc['_meta']; integ=meta['integrity']
    if set(doc['profiles']) != PROFILES or 'ott_navigator_api' in meta:
        raise ValueError('Expected original 12-profile homologated master')
    signature=integ['self_sha256']; integ['self_sha256']=''
    if digest(canonical(doc))!=signature: raise ValueError('Source canonical SHA-256 mismatch')
    template=json.loads(Path(__file__).with_name('integration-template.json').read_bytes())
    template['source']={'file':source.name,'bytes':len(raw),'sha256':digest(raw),'self_sha256':signature,'self_sha256_verified':True,'version':meta['version'],'profile_count':12}
    index={}
    for pid,p in doc['profiles'].items():
        s=p['settings']; o=p['output_scale']; b=p['buffer_policy']['effective']
        if not 0<b['min_ms']<=b['target_ms']<=b['max_ms']: raise ValueError('Invalid buffer envelope: '+pid)
        index[pid]={'profile_resolution_declared':p['resolution'],'source_resolution_declared_px':o['real_source_px'],'source_measured':False,'output_canvas_target_px':o['canvas_px'],'output_route':o['route'],'nominal_bitrate_mbps':s['bitrate'],'nominal_fps':s['fps'],'codec_declared':s['codec'],'effective_buffer_policy':b,'execution_declaration':p['execution']['status'],'runtime_verified':False}
    template['runtime_contract']['profile_index']=index
    meta['ott_navigator_api']=template
    integ['self_sha256']=digest(canonical(doc))
    os.umask(0o077)
    with target.open('x',encoding='utf-8',newline='\n') as f:
        json.dump(doc,f,ensure_ascii=False,indent=2,allow_nan=False);f.write('\n')
    print('Generated private master; 12 profiles preserved; source digest:',digest(raw))

if __name__=='__main__':
    parser=argparse.ArgumentParser(); parser.add_argument('source',type=Path); parser.add_argument('target',type=Path); args=parser.parse_args(); prepare(args.source,args.target)
