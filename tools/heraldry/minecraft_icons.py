"""Compile heraldry into crisp 32px item sprites (stored at the pack's 64px size).

Uses original vanilla iron-item silhouettes and the house motif sources. No
photographic materials are sampled. Filtered motif reduction is thresholded to hard pixel edges.
"""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
from PIL import Image, ImageDraw, ImageOps, ImageColor

P = Path(__file__).resolve().parents[2]
A = P / 'src/main/resources/assets/medieval_coins'
VANILLA = Path.home()/'.gradle/caches/forge_gradle/minecraft_repo/versions/1.20.1/client.jar'
COLORS = {'feran':'#537e98','goodbrook':'#c6cac0','linster':'#a92735','rok':'#346749','rollingford':'#8a572f','roxton':'#b58139','wyne':'#9f2a38','banefort':'#8e9a9b','chalk':'#d8d1b6'}
SUFFIXES = ['sigil','portable_standard','iron_helmet','iron_chestplate','iron_leggings','iron_boots','horse_armor','banner','flag','long_banner','grand_banner','tower_flag']

def save(im, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)

def shade(color, factor):
    return tuple(max(0, min(255, round(c*factor))) for c in ImageColor.getrgb(color)) + (255,)

def motif(house):
    source = Image.open(P/'artwork/heraldry'/f'{house}.png').convert('RGBA')
    source = source.crop(source.getchannel('A').getbbox())
    return source

def stamp(canvas, source, box):
    x,y,x1,y1 = box
    fitted = ImageOps.contain(source, (x1-x,y1-y), Image.Resampling.LANCZOS)
    alpha = fitted.getchannel('A').point(lambda value: 255 if value >= 64 else 0)
    # Quantize a small motif once at its intended pixel resolution.
    fitted = fitted.convert('RGB').quantize(colors=10, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert('RGBA')
    fitted.putalpha(alpha)
    canvas.alpha_composite(fitted,(x+(x1-x-fitted.width)//2,y+(y1-y-fitted.height)//2))

def cloth(d, box, color):
    x,y,x1,y1=box
    d.rectangle(box,fill='#382f29')
    d.rectangle((x+1,y+1,x1-1,y1-1),fill=color)
    d.line((x+1,y+1,x1-1,y+1),fill='#d7b66b')
    d.line((x+1,y1-1,x1-1,y1-1),fill='#a88343')
    d.line((x+2,y+2,x+2,y1-2),fill=shade(color,1.22))
    d.line((x1-2,y+2,x1-2,y1-2),fill=shade(color,.72))

def banner(symbol,color,kind):
    im=Image.new('RGBA',(32,32));d=ImageDraw.Draw(im)
    if kind in ['flag','tower_flag','portable_standard']:
        d.rectangle((4,3,5,29),fill='#483628');d.line((4,4,4,28),fill='#9b7750')
        d.rectangle((3,2,6,4),fill='#6e4b26');d.rectangle((4,1,5,2),fill='#dfbc64')
        cloth(d,(6,5,28,20),color)
        d.rectangle((28,5,29,8),fill=color);d.rectangle((28,17,29,20),fill=color)
        stamp(im,symbol,(10,7,25,19))
        if kind!='portable_standard':
            d.rectangle((1,29,9,30),fill='#41464b');d.line((2,28,8,28),fill='#969c9a')
        if kind=='tower_flag':d.line((6,22,6,27),fill='#d7b66b')
    else:
        x0,x1=(11,23) if kind=='long_banner' else ((5,27) if kind=='grand_banner' else (8,24))
        bottom=29 if kind in ['grand_banner','long_banner'] else 27
        cloth(d,(x0,6,x1,bottom),color)
        d.rectangle((x0-2,3,x1+2,5),fill='#61482d');d.line((x0-2,3,x1+2,3),fill='#d7b66b')
        d.rectangle((x0+2,4,x0+3,7),fill='#c3b797');d.rectangle((x1-3,4,x1-2,7),fill='#c3b797')
        if kind=='grand_banner':
            d.rectangle((x0+5,bottom,x1-5,bottom+1),fill='#a88343')
        stamp(im,symbol,(x0+3,10,x1-2,bottom-3))
    return im

def armor(vanilla,symbol,color,kind):
    with ZipFile(VANILLA) as archive:
        im=Image.open(BytesIO(archive.read(f'assets/minecraft/textures/item/iron_{kind}.png'))).convert('RGBA').resize((32,32),Image.Resampling.NEAREST)
    alpha=im.getchannel('A').copy()
    d=ImageDraw.Draw(im)
    if kind=='chestplate':
        cloth(d,(10,10,21,26),color)
        stamp(im,symbol,(12,12,20,23))
        d.line((9,27,22,27),fill='#57462d');d.rectangle((15,26,16,28),fill='#dbb968')
    elif kind=='horse_armor':
        cloth(d,(6,12,24,24),color)
        stamp(im,symbol,(13,13,23,23))
        d.rectangle((7,12,9,23),fill='#b6bdbc');d.line((8,13,8,22),fill='#e2e1d2')
    elif kind=='helmet':
        d.rectangle((5,10,26,12),fill=shade(color,.65));d.line((5,10,26,10),fill='#d7b66b');d.line((6,11,25,11),fill=color)
    elif kind=='leggings':
        d.rectangle((8,6,23,9),fill=color);d.line((8,6,23,6),fill='#d7b66b')
        d.line((10,10,10,24),fill=shade(color,.85));d.line((21,10,21,24),fill=shade(color,.85))
    else:
        for x in [4,20]:
            d.rectangle((x,15,x+7,18),fill=shade(color,.75));d.line((x,15,x+7,15),fill='#d7b66b');d.line((x,16,x+7,16),fill=color)
    im.putalpha(alpha)
    return im

def build():
    rows=[]
    for house,color in COLORS.items():
        symbol=motif(house)
        # Same motif is used by small/large banners, hand standard and armor.
        if house=='linster':
            texture=Image.new('RGBA',(128,128));stamp(texture,symbol,(12,12,116,116))
            save(texture,A/'textures/block/houses/linster.png')
        icons={}
        for kind in ['helmet','chestplate','leggings','boots','horse_armor']:
            suffix='horse_armor' if kind=='horse_armor' else 'iron_'+kind
            icons[suffix]=armor(VANILLA,symbol,color,kind)
        for kind in ['banner','flag','long_banner','grand_banner','tower_flag','portable_standard']:
            icons[kind]=banner(symbol,color,kind)
        sigil=Image.new('RGBA',(32,32));d=ImageDraw.Draw(sigil)
        d.polygon([(8,3),(24,3),(28,7),(28,24),(24,28),(8,28),(3,24),(3,8)],fill='#4b3521')
        d.polygon([(8,4),(23,4),(27,8),(27,23),(23,27),(8,27),(4,23),(4,8)],fill='#bb914b')
        d.rectangle((7,7,24,24),fill=color);d.line((7,7,24,7),fill='#e0bd6e')
        stamp(sigil,symbol,(8,8,24,24));icons['sigil']=sigil
        for suffix,im in icons.items():
            save(im.resize((64,64),Image.Resampling.NEAREST),A/'textures/item'/f'{house}_{suffix}.png')
        rows.append((house,icons))
    preview=Image.new('RGB',(1024,9*98+54),'#1b2025');d=ImageDraw.Draw(preview)
    d.text((16,12),'RENBLOOD / 32px heraldic inventory sprites / nearest-neighbor preview',fill='#e8d2a7')
    for index,(house,icons) in enumerate(rows):
        y=48+index*98;d.text((16,y+30),house.upper(),fill='#dfd2ba')
        for col,suffix in enumerate(SUFFIXES):
            icon=icons[suffix].resize((64,64),Image.Resampling.NEAREST)
            preview.paste(icon,(116+col*74,y),icon)
    save(preview,P/'docs/heraldry-minecraft-icons-preview.png')
    print('108 house icons compiled on a 32px grid; Lynster motif packed without shield.')

if __name__=='__main__':build()
