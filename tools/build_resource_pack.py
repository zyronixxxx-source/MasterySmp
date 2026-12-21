#!/usr/bin/env python3
"""Generate the original Mastery SMP resource pack using only Python stdlib."""
import json, math, os, struct, zlib, zipfile, sys
from pathlib import Path
OUT=Path(sys.argv[1]); ROOT=OUT/'pack'; NS=ROOT/'assets'/'mastery'
def png(path,w,h,pixels):
    path.parent.mkdir(parents=True,exist_ok=True)
    raw=b''.join(b'\x00'+bytes(pixels[y*w*4:(y+1)*w*4]) for y in range(h))
    def chunk(tag,data): return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data)&0xffffffff)
    data=b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2I5B',w,h,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw,9))+chunk(b'IEND',b'')
    path.write_bytes(data)
def canvas(w=32,h=32): return [0]*(w*h*4)
def put(p,w,x,y,c):
    if 0<=x<w and 0<=y<len(p)//(w*4): p[(y*w+x)*4:(y*w+x)*4+4]=list(c)
def line(p,w,a,b,c,thick=1):
    x0,y0=a; x1,y1=b; steps=max(abs(x1-x0),abs(y1-y0),1)
    for i in range(steps+1):
        x=round(x0+(x1-x0)*i/steps); y=round(y0+(y1-y0)*i/steps)
        for dx in range(-thick,thick+1):
            for dy in range(-thick,thick+1): put(p,w,x+dx,y+dy,c)
def circle(p,w,cx,cy,r,col,fill=False):
    for y in range(cy-r,cy+r+1):
        for x in range(cx-r,cx+r+1):
            d=(x-cx)**2+(y-cy)**2
            if (d<=r*r if fill else (r-1)**2<=d<=r*r): put(p,w,x,y,col)
def icon(kind,color):
    w=h=32;p=canvas()
    circle(p,w,16,16,14,(13,16,28,255),True);circle(p,w,16,16,13,(*color,255),False)
    hi=(*tuple(min(255,int(v*1.25)) for v in color),255); dark=(*tuple(int(v*.5) for v in color),255)
    if kind=='sword':
        line(p,w,(9,24),(23,7),hi,2);line(p,w,(7,22),(13,27),dark,1);line(p,w,(17,12),(23,18),hi,1)
    elif kind=='axe':
        line(p,w,(11,26),(21,7),hi,2);line(p,w,(17,11),(25,8),hi,2);line(p,w,(17,11),(22,18),dark,2)
    elif kind=='bow':
        line(p,w,(10,6),(10,26),hi,1);line(p,w,(10,6),(22,16),hi,1);line(p,w,(22,16),(10,26),hi,1);line(p,w,(8,16),(25,16),dark,1)
    elif kind=='shield':
        line(p,w,(9,8),(23,8),hi,2);line(p,w,(9,8),(11,22),hi,1);line(p,w,(23,8),(21,22),hi,1);line(p,w,(11,22),(16,27),hi,1);line(p,w,(21,22),(16,27),hi,1)
    else:
        circle(p,w,16,16,7,hi,False);line(p,w,(16,6),(16,26),hi,1);line(p,w,(6,16),(26,16),hi,1);circle(p,w,16,16,3,hi,True)
    return p
colors={'sword':(56,190,255),'axe':(255,143,60),'bow':(181,113,255),'shield':(66,224,164),'survival':(157,215,91)}
for k,c in colors.items():
    png(NS/'textures'/'gui'/(k+'_icon.png'),32,32,icon(k,c))
    # Bitmap font providers require a real 16x16 glyph image. The old code
    # sliced the first 1024 bytes from a 32x32 RGBA buffer, which is not a resize.
    source=icon(k,c)
    small=[]
    for y in range(16):
        for x in range(16):
            offset=((y*2)*32+(x*2))*4
            small.extend(source[offset:offset+4])
    png(NS/'textures'/'font'/(k+'.png'),16,16,small)
# Distinct passive, active and ultimate ability badges for every path.
for kind,c in colors.items():
    for role in ('passive','active','ultimate'):
        p=icon(kind,c)
        if role=='passive':
            circle(p,32,25,7,4,(245,245,255,255),True)
        elif role=='active':
            line(p,32,(24,3),(25,10),(245,245,255,255),1)
            line(p,32,(21,7),(28,7),(245,245,255,255),1)
        else:
            circle(p,32,25,7,5,(245,245,255,255),False)
            circle(p,32,25,7,2,(245,245,255,255),True)
        png(NS/'textures'/'gui'/(kind+'_'+role+'.png'),32,32,p)
        model={'parent':'minecraft:item/generated','textures':{'layer0':f'mastery:gui/{kind}_{role}'}}
        mp=ROOT/'assets'/'mastery'/'models'/'item'/(kind+'_'+role+'.json')
        mp.parent.mkdir(parents=True,exist_ok=True)
        mp.write_text(json.dumps(model,indent=2),encoding='utf8')
# Decorative effect atlases, each original and transparent.
for name,color in [('sword_slash',(70,205,255)),('axe_shockwave',(255,145,65)),('bow_energy',(185,120,255)),('shield_barrier',(70,230,175)),('survival_aura',(165,220,100)),('ultimate_burst',(205,145,255)),('projectile_core',(190,235,255))]:
    w=h=64;p=canvas(w,h)
    if name in ('sword_slash','bow_energy','projectile_core'):
        for i in range(4,60):
            y=int(32+math.sin(i/8)*10)
            for t in range(2): put(p,w,i,y+t,(*color, max(40,255-abs(i-32)*5)))
    else:
        for r in range(8,30,4): circle(p,w,32,32,r,(*color,210),False)
        for i in range(12):
            a=i*math.pi/6; line(p,w,(32+int(12*math.cos(a)),32+int(12*math.sin(a))),(32+int(29*math.cos(a)),32+int(29*math.sin(a))),(*color,180),0)
    png(NS/'textures'/'effects'/(name+'.png'),w,h,p)
# GUI and HUD backgrounds
for name,w,h in [('panel',256,128),('hud_bar',256,32)]:
    p=canvas(w,h)
    for y in range(h):
        for x in range(w):
            edge=min(x,y,w-1-x,h-1-y)
            col=(9,11,21,225) if edge>3 else ((105,75,190,255) if edge==0 else (35,40,65,255))
            put(p,w,x,y,col)
    png(NS/'textures'/'gui'/(name+'.png'),w,h,p)
# Font glyph map; each PUA character is shipped as a standalone 16x16 bitmap.
glyphs={'sword':'\ue000','axe':'\ue001','bow':'\ue002','shield':'\ue003','survival':'\ue004'}
providers=[]
for name,ch in glyphs.items():
    providers.append({'type':'bitmap','file':f'mastery:font/{name}.png','ascent':14,'height':16,'chars':[ch]})
fontdir=ROOT/'assets'/'mastery'/'font';fontdir.mkdir(parents=True,exist_ok=True)
(fontdir/'mastery.json').write_text(json.dumps({'providers':providers},indent=2),encoding='utf8')
# New-format item definitions (26.2) point to the raw models below.
# These are optional pack-side models; the plugin deliberately keeps vanilla item
# models active so the server remains visually safe when this pack is not installed.
itemsdir=ROOT/'assets'/'mastery'/'items'
itemsdir.mkdir(parents=True,exist_ok=True)
for kind in colors:
    for role in ('token','passive','active','ultimate'):
        model_name=kind+'_'+role
        definition={'model':{'type':'minecraft:model','model':f'mastery:item/{model_name}'}}
        (itemsdir/(model_name+'.json')).write_text(json.dumps(definition,indent=2),encoding='utf8')
# Custom item models with texture references; models are usable by pack-side integrations.
for i,(name,mat) in enumerate([('sword','iron_sword'),('axe','iron_axe'),('bow','bow'),('shield','shield'),('survival','golden_apple')],1):
    model={'parent':'minecraft:item/generated','textures':{'layer0':f'mastery:gui/{name}_icon'}}
    path=ROOT/'assets'/'mastery'/'models'/'item'/(name+'_token.json');path.parent.mkdir(parents=True,exist_ok=True);path.write_text(json.dumps(model,indent=2),encoding='utf8')
(ROOT/'pack.mcmeta').write_text(json.dumps({'pack':{'min_format':88,'max_format':88,'description':'§5MASTERY SMP §8| §bFive paths. One legacy.'}},indent=2),encoding='utf8')
(ROOT/'README.txt').write_text('MASTERY SMP RESOURCE PACK (Minecraft Java 26.2)\nIncludes original mastery icons, bitmap glyph assets, GUI panels and effect artwork.\nThe plugin intentionally uses vanilla-safe item models and HUD labels when the pack is absent. These assets are optional companion art for pack-enabled integrations.\nParticle effects are rendered with vanilla particle types by the plugin; the pack does not replace Minecraft particle atlases.\n',encoding='utf8')
OUT.mkdir(parents=True,exist_ok=True)
zip_path=OUT/'MasterySMP_ResourcePack.zip'
with zipfile.ZipFile(zip_path,'w',zipfile.ZIP_DEFLATED,9) as z:
    for f in ROOT.rglob('*'):
        if f.is_file(): z.write(f,f.relative_to(ROOT).as_posix())
# Validate JSON, PNG signatures, font character mapping, item definitions and model targets.
for f in ROOT.rglob('*.json'): json.loads(f.read_text(encoding='utf8'))
def validate_png(path):
    data=path.read_bytes()
    if data[:8]!=b'\x89PNG\r\n\x1a\n':
        raise SystemExit(f'Invalid PNG signature: {path}')
    offset=8; width=height=None; compressed=[]; saw_end=False
    while offset<len(data):
        if offset+12>len(data): raise SystemExit(f'Truncated PNG chunk: {path}')
        length=struct.unpack('>I',data[offset:offset+4])[0]
        tag=data[offset+4:offset+8]; start=offset+8; end=start+length
        if end+4>len(data): raise SystemExit(f'Truncated PNG payload: {path}')
        payload=data[start:end]
        expected=struct.unpack('>I',data[end:end+4])[0]
        if zlib.crc32(tag+payload)&0xffffffff!=expected: raise SystemExit(f'PNG CRC mismatch: {path}')
        if tag==b'IHDR':
            width,height,depth,color,compression,filter_method,interlace=struct.unpack('>2I5B',payload)
            if depth!=8 or color!=6 or compression!=0 or filter_method!=0 or interlace!=0:
                raise SystemExit(f'Unsupported PNG encoding: {path}')
        elif tag==b'IDAT': compressed.append(payload)
        elif tag==b'IEND': saw_end=True; offset=end+4; break
        offset=end+4
    if not saw_end or width is None or height is None or not compressed:
        raise SystemExit(f'Incomplete PNG structure: {path}')
    raw=zlib.decompress(b''.join(compressed))
    if len(raw)!=(width*4+1)*height:
        raise SystemExit(f'Invalid PNG pixel payload size: {path}')
for f in ROOT.rglob('*.png'):
    validate_png(f)
font=json.loads((fontdir/'mastery.json').read_text())
for provider in font['providers']:
    image_path=ROOT/'assets'/'mastery'/'textures'/'font'/Path(provider['file']).name
    assert image_path.exists()
    assert struct.unpack('>II', image_path.read_bytes()[16:24])==(16,16)
expected_models={kind+'_'+role for kind in colors for role in ('token','passive','active','ultimate')}
actual_models={path.stem for path in itemsdir.glob('*.json')}
assert actual_models==expected_models, f'Missing or unexpected item definitions: {expected_models ^ actual_models}'
for definition in itemsdir.glob('*.json'):
    model_id=json.loads(definition.read_text())['model']['model']
    namespace,path=model_id.split(':',1)
    model_path=ROOT/'assets'/namespace/'models'/(path+'.json')
    assert model_path.exists(), f'Missing raw model: {model_id}'
    model=json.loads(model_path.read_text(encoding='utf8'))
    for texture in model.get('textures',{}).values():
        if texture.startswith('#'):
            continue
        texture_ns,texture_path=texture.split(':',1)
        texture_file=ROOT/'assets'/texture_ns/'textures'/(texture_path+'.png')
        assert texture_file.exists(), f'Missing texture {texture} referenced by {model_path}'
meta=json.loads((ROOT/'pack.mcmeta').read_text(encoding='utf8'))['pack']
assert meta.get('min_format')==88 and meta.get('max_format')==88, 'Resource pack metadata must target Java 26.2 resource format 88'
with zipfile.ZipFile(zip_path) as archive:
    assert 'pack.mcmeta' in archive.namelist(), 'pack.mcmeta must be at ZIP root'
    corrupt=archive.testzip()
    assert corrupt is None, f'Corrupt ZIP entry: {corrupt}'
print(f'Generated {zip_path} with {sum(1 for f in ROOT.rglob("*") if f.is_file())} assets; JSON, PNG, texture references, metadata and ZIP integrity passed.')
