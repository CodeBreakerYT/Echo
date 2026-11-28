"""Converts a VRM 0.x file into a Filament/Android friendly GLB:
- fixes escaped mime types, replaces KHR_materials_unlit with lit PBR
- relaxes the T-pose by lowering the upper arms.
Usage: python vrm_to_glb.py in.vrm out.glb"""
import sys,struct,json
src,dst=sys.argv[1:3]
d=open(src,'rb').read()
jl,_=struct.unpack('<II',d[12:20]); j=json.loads(d[20:20+jl]); rest=d[20+jl:]
n=0
for m in j.get('materials',[]):
    ex=m.get('extensions',{})
    if 'KHR_materials_unlit' in ex:
        del ex['KHR_materials_unlit']; n+=1
        pbr=m.setdefault('pbrMetallicRoughness',{}); pbr['metallicFactor']=0.0; pbr['roughnessFactor']=0.9
    if not ex: m.pop('extensions',None)
for k in ('extensionsUsed','extensionsRequired'):
    if k in j: j[k]=[e for e in j[k] if e!='KHR_materials_unlit']
import math
# --- cosmic stylisation: tint clothes, add soft emissive glow (hair emissive was pure white = washed out) ---
STYLE={'HAIR':([1,.86,.95,1],[.20,.05,.13]),'Tops':([.78,.70,1,1],[.08,.05,.20]),'Bottoms':([.62,.45,1,1],[.16,.05,.36]),
       'Shoes':([.7,.8,1,1],[0,.10,.14]),'EyeIris':([1,1,1,1],[.30,.45,.55])}
for m in j['materials']:
    for k,(bc,em) in STYLE.items():
        if k in m['name']:
            m['pbrMetallicRoughness']['baseColorFactor']=bc; m['emissiveFactor']=em
ang=math.radians(68)
for nd in j['nodes']:
    nm=nd.get('name','')
    if nm=='J_Bip_L_UpperArm': nd['rotation']=[0,0,math.sin(ang/2),math.cos(ang/2)]
    if nm=='J_Bip_R_UpperArm': nd['rotation']=[0,0,-math.sin(ang/2),math.cos(ang/2)]
b=json.dumps(j,separators=(',',':')).encode()
b+=b' '*((4-len(b)%4)%4)
out=d[:12]+struct.pack('<II',len(b),0x4E4F534A)+b+rest
out=out[:8]+struct.pack('<I',len(out))+out[12:]
open(dst,'wb').write(out)
print('unlit mats fixed:',n,'mimes:',{i.get('mimeType') for i in j['images']})
