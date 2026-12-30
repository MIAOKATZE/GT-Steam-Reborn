# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Bake the Prosperity atlas with ToolGT-材质烘焙, then publish lossless 16px sprites.

python -B -X utf8 tools/prosperity/bake_textures.py --write
Omit --write to verify checked-in sprites. The ordinary build needs no Python or ToolGT.
"""
import argparse
import hashlib
import io
import json
import os
import sys
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parents[2]
TEXTURES = ROOT / 'src/main/resources/assets/gtsr/textures'
TOOL = Path(os.environ.get('TOOLGT_MATERIAL', ROOT.parent / 'ToolGT-材质烘焙'))
sys.path.insert(0, str(TOOL))
import pixelcraft as tool

# Shared light from the upper left. Index 0 is the occlusion colour, 6 a specular edge.
def ramp(colors):
    return ['#' + code for code in colors.split()]


iron = ramp('1c2225 303536 424849 565d5b 727971 9ca294 d3d0ac')
steel = ramp('172126 28343b 3f5059 596d73 778d8b a2b6ac dce1cb')
brass = ramp('302528 513931 775539 997143 bf9456 e0ba77 ffe4a3')
oxide = ramp('231f22 40302b 5c3c31 80513b 9d6545 bb8661 dfb488')
patina = ramp('192729 243b3a 35504b 47675b 638a74 8ab49a c5d8ab')
slate = ramp('1d2228 303438 45474a 555857 676961 808178 a3a492')
bone = ramp('433f3b 635d51 837965 a1967e b7af96 d0c7a8 ebe1c2')
cedar = ramp('2a2120 3c2d28 533b30 684b37 865f42 a67c54 c79c69')
wine = ramp('261e23 40242a 603033 823d38 a85142 ce7255 eaa877')
indigo = ramp('141b27 222c40 334258 46597a 627c93 8ba2aa c5d1c3')
amber = ramp('442324 773b2c b45c34 dc883b f7b956 ffdf8a fff6c1')
aqua = ramp('10242c 16424b 21616a 368389 59acaa 91d4be d4f3cd')
clear = (0, 0, 0, 0)


class Tile:
    """Author a ToolGT draw recipe. Marks remain on the integer texel grid."""
    def __init__(self, base=clear):
        self.base = base
        self.layers = []

    def box(self, c, x, y, w, h, stroke=None, op='rect'):
        self.layers.append(dict(op=op, at=(x, y), size=(w, h), fill=c, stroke=stroke))

    def oval(self, c, x, y, w, h, stroke=None):
        self.box(c, x, y, w, h, stroke, 'ellipse')

    def line(self, c, *xy, width=1):
        self.layers.append(dict(op='line', points=list(zip(xy[::2], xy[1::2])), fill=c, width=width))

    def stamp(self, p, x, y, rows, **extra):
        inks = {str(i): c for i, c in enumerate(p)}
        self.layers.append(dict(op='stamp', at=(x, y), rows=rows.split(), inks={**inks, **extra}))

    def draw(self):
        return tool.paint(dict(version=1, blocks=[1, 1], density=16, seed=29,
                               palette='steel', background=self.base, layers=self.layers))


def bevel(t, p, x, y, w, h):
    t.box(p[2], x, y, w, h, p[0])
    t.line(p[4], x+1, y+h-2, x+1, y+1, x+w-2, y+1)
    t.line(p[1], x+w-2, y+2, x+w-2, y+h-2, x+2, y+h-2)
    t.line(p[5], x+2, y+1, x+w//2, y+1)


# Pigments on exposed masonry and neglected machinery are dulled by dust.
_iron = ramp('222425 343535 434444 505252 626564 7b7e79 96978c')
_steel = ramp('262b2d 383e40 4a5357 5a6469 6b767b 899295 a6afaa')
_brass = ramp('322e29 51463b 71614b 918062 ac9874 c3af8c d6c7a8')
_oxide = ramp('312a28 493834 634b42 785c50 896b5c 9c8071 b89f87')
_patina = ramp('252c29 38423d 49574f 59695e 6e7d70 859282 a2ad9b')
_slate = ramp('262628 353637 484949 585956 686962 808178 96968b')
_bone = ramp('514c46 6d675d 857e70 9e9787 afa996 c4bda9 d7cfb9')
_silt = ramp('343029 4d4940 635f54 797467 898373 9c9584 b6ad98')
_cedar = ramp('302824 42362e 554537 695545 806954 99806a b49b7e')
_wine = ramp('2f2728 493638 604344 765351 8a635c a5786d c39984')
_indigo = ramp('20262e 333c47 495260 5b6777 76879a a6b7bf dce2dc')
_amber = ramp('413328 6c503b 96714c b48e5f d5b37c e9d4a6 f8e9c7')
_aqua = ramp('1f2e30 32494a 4a6869 618787 82aaa6 adcac1 d8e5d5')


def bolts(t, p=_iron, inset=2):
    for x in (inset, 14-inset):
        for y in (inset, 14-inset):
            t.stamp(p, x, y, '43 10')


def plate(p=_iron):
    t = Tile(p[3])
    # Only the bottom and right edges form a seam. The rolled lip wears through
    # in short runs, leaving a plain field between the fasteners.
    t.line(p[1], 0, 15, 15, 15, 15, 0)
    t.line(p[2], 0, 14, 14, 14, 14, 1)
    t.line(p[4], 0, 10, 0, 0, 11, 0)
    t.box(p[5], 2, 0, 3, 1)
    t.stamp(p, 7, 3, '....2. ...24. ..24.. .2....')
    t.stamp(p, 2, 10, '....22 ...24. .22... 2.....')
    t.stamp(_oxide, 0, 9, '2..... 32.... 32.... 232... 32232. 212222')
    t.stamp(_oxide, 12, 0, '..2 .32 ..2 ... ..2')
    bolts(t, p)
    return t


def pipe(t, p, x, y, h):
    for i, shade in enumerate((0, 3, 4, 3, 3, 2, 1, 0)):
        t.box(p[shade], x+i, y, 1, h)
    for a in (y, y+h-3):
        t.stamp(p, x, a, '34544321 23333221 11111110')
    t.stamp(_oxide, x+4, y+2, '...2 ..21 ..2. ..2.')
    t.box(p[5], x+2, y+3, 1, min(3, h-5))


def dial(t, x, y):
    t.oval(_brass[4], x, y, 10, 10, _iron[0])
    t.oval(_bone[4], x+1, y+1, 8, 8, _brass[1])
    t.stamp(_iron, x+2, y+2, '..00.. .0..0. 0....0 ...... ...... ..11..')
    t.line(_wine[2], x+4, y+5, x+7, y+2)
    t.box(_iron[0], x+4, y+5, 2, 1)
    t.line(_bone[5], x+2, y+1, x+4, y+1)


def brick(p, h=4, w=8, shift=0):
    # Paint whole courses before cropping. A stretcher crossing the boundary
    # carries its chips and bedding planes across the join.
    t = Tile(p[2])
    for row, y in enumerate(range(0, 16, h)):
        joints = (0, w//2, 1, w//2-1) if h == 4 else (0, w//2)
        for x in range(joints[row]-w, 16, w):
            i = (row*2 + (x % 16)//w + shift) % 8
            shade = (3, 3, 4, 3, 3, 4, 3, 3)[i]
            t.box(p[shade], x, y, w-1, h-1)
            lip = (0, 3, 1, 0, 2, 0, 1, 3)[i]
            t.box(p[shade+1], x+lip, y, (w-2-lip)//2+1, 1)
            chip = (2, 1, 0, 2, 3, 1, 4, 0)[i]
            if chip:
                t.box(p[shade-1], x+w-1-chip, y+h-2, chip, 1)
            if i in (0, 4, 5):
                t.box(p[1], x+w-2, y+h-1, 2, 1)
            if h > 4:
                if i in (0, 5):
                    t.stamp(p, x+w-5, y, '...2 ..23 .24. .3..')
                if i in (2, 3, 6):
                    t.stamp(p, x, y+4, '...33 .33.. 23...')
                if w == 16:
                    t.stamp(p, x+2, y+2, '....44.. ..44.... 34......' if row else '......22 ....2234 ...24...')
    return t


def shingles(p):
    t = Tile(p[1])
    for y in (0, 8):
        for x in range(-4 if y else 0, 16, 8):
            t.stamp(p, x, y, '''
                23333221 34433322 34333322 34333322
                34333222 33333221 23332211 11221111''')
    t.stamp(p, 5, 4, '.21 21. 4..')
    t.stamp(p, 14, 9, '54 4. 3.')
    return t


def board(p=_cedar):
    t = Tile(p[1])
    for y, x, grain in [(0, 2, 6), (4, 12, 1), (8, 6, 9), (12, 15, 3)]:
        t.box(p[3], 0, y, 16, 3)
        t.box(p[4], grain-1, y, 6, 1)
        t.stamp(p, grain, y+1, '....222 .2224..')
        t.box(p[2], x, y, 1, 3)
        t.box(p[1], x, y+2, 1, 1)
    t.stamp(p, 4, 12, '..44.. .2122. 224...')
    return t


def grate(p, bg=clear):
    t = Tile(bg)
    for x in range(0, 16, 4):
        t.box(p[1], x, 0, 2, 16)
        t.box(p[3], x, 0, 1, 16)
        t.box(p[4], x, 3 if x % 8 else 11, 1, 3)
    for y in (0, 8):
        t.box(p[0], 0, y, 16, 3)
        t.box(p[3], 0, y, 16, 2)
        t.box(p[4], 0, y, 16, 1)
        for x in (0, 8):
            t.stamp(p, x, y, '42 10')
    t.stamp(_oxide, 4, 9, '32 21 2.')
    return t


def lamp(p=_amber):
    # A recessed glass mantle in an octagonal cast surround. Reserve the
    # whitest pixels for the filament and the bead along the upper left.
    t = Tile(_iron[2])
    t.box(_iron[1], 0, 0, 16, 16, _iron[0])
    t.stamp(_brass, 1, 1, '''
        ...34455443... ..4311111133.. .421......123. 431........122
        41..........12 41..........12 41..........12 31..........12
        31..........12 31..........12 321........122 .321......122.
        ..3211111122.. ...22222222...''')
    t.stamp(p, 3, 3, '''
        ..233332.. .34555432. 3555555542 3544554543 3445665443
        3445665443 3445554443 2444444432 .23333332. ..222222..''')
    for x in (5, 10):
        t.box(_brass[1], x, 3, 1, 10)
        t.box(_brass[3], x, 4, 1, 4)
    bolts(t, _iron, 1)
    return t


def architecture():
    t = plate()
    t.stamp(_brass, 3, 3, '''
        ...0440... ..044440.. .04.44.40. 04..44..40 4444664444
        04..44..40 .04.44.40. ..044440.. ...0440...''')
    tiles = [brick(_bone), brick(_slate, 8), brick(_oxide), brick(_steel, 8, 16),
             shingles(_patina), shingles(_wine), plate(), Tile(_iron[1]),
             brick(_wine, 4, 16), plate(_brass), Tile(_indigo[2]), board(),
             brick(_steel, 8), lamp(_indigo), Tile(_iron[1]), brick(_slate, 4, 8, 3)]
    for x in (4, 11):
        tiles[6].box(_iron[0], x, 0, 1, 16)
        tiles[6].box(_iron[4], x+1, 0, 1, 16)
    for y in range(-4, 16, 4):
        for x in range(-4 if y % 8 else 0, 16, 8):
            tiles[7].stamp(_brass, x, y, '..3443.. .41..12. 31....20 31....20 .21..10. ..2112..')
    tiles[8].stamp(_amber, 0, 5, '''
        .....10......... ...01210....0110 3334521222234323 11110...01121111 ..........01....''')
    tiles[9].stamp(_iron, 0, 5, '2...22222...2222 .22221...22221.. 2221...22221...2 21...22221...222 ...22221...22221 .11111...11111..')
    for y in (0, 8):
        for x in (0, 8):
            tiles[10].stamp(_indigo, x, y, '43.33.34 3.3443.3 .33..33. 34.43.43 34.33.43 .33..33. 3.3443.3 43.33.34')
    tiles[12].line(_steel[4], 2, 0, 6, 5, 6, 8, 11, 12, 12, 15)
    tiles[12].line(_steel[4], 6, 8, 3, 10, 0, 10)
    tiles[12].stamp(_steel, 4, 3, '5.. .5. ..5')
    for x in (0, 8):
        pipe(tiles[14], _steel, x, 0, 16)
        tiles[14].stamp(_aqua, x+2, 3, '343 454 454 453 453 453 453 564 553 342')
    out = {'ruins_masonry_'+str(i): img for i, img in enumerate(tiles)}
    out.update(ruins_oath_inscription=t, ruins_amber_lamp=lamp(), ruins_rust_floor_grate=grate(_oxide),
               ruins_rust_riveted_plate=plate(_oxide), ruins_component_metal=plate(_steel),
               ruins_slag_masonry=brick(_slate, 8, 16), ruins_furnace_firebrick=brick(_oxide, 4, 8, 1),
               ruins_firebrick_stairs=brick(_oxide, 4, 8, 2), ruins_firebrick_slab=brick(_oxide, 4, 8, 5),
               ruins_verdigris_pressed_brick=brick(_patina), ruins_riveted_plate_slab=plate(_oxide),
               ruins_riveted_plate_stairs=plate(_oxide), ruins_rootbound_brick=brick(_silt, 8, 16, 3),
               ruins_mossroot_paving=brick(_slate, 8, 8, 6), ruins_rootwood_archive=board(),
               ruin_debris_chimney=brick(_oxide, 4, 16), ruin_debris_sleeper=board(),
               ruin_debris_rivet_plate=plate(_oxide), ruined_casing_rusted=plate(_oxide),
               ruined_casing_sooted=plate(_iron), ruined_casing_porcelain=plate(_bone))
    # Wood swells out of a recessed joint and disappears under the next block.
    t = out['ruins_rootbound_brick']
    t.stamp(_silt, 0, 4, '....22 ..222. 212...')
    t.stamp(_silt, 9, 12, '...444. ..43... 33....2')
    t.stamp(_cedar, 0, 0, '''
        ......321....... ......432....... ......2321...... .......321......
        .......432...... .......4321..... ......34221122.. 322223432....123
        ..122321........ ....321......... ....32.......... ...32...........
        ...2............ ................ ................ ......222.......''')
    t.stamp(_patina, 8, 6, '.....32 .323221 ....2..')
    t = out['ruins_mossroot_paving']
    t.stamp(_patina, 0, 0, '.....432. ......32. .......2. .......2.')
    t.stamp(_patina, 0, 5, '...4..........42 .4433........432 33212332......23 ...32........... ...2............')
    t.stamp(_patina, 3, 13, '.......4... .43...3432. 23321122232')
    for name in ['ruins_riveted_plate_slab', 'ruins_riveted_plate_stairs']:
        out[name].box(_oxide[0], 0, 7, 16, 1)
        out[name].box(_oxide[4], 0, 8, 16, 1)
    out['ruins_riveted_plate_stairs'].stamp(_iron, 0, 0, '3434343434343434 1212121212121212')
    out['ruined_casing_porcelain'].stamp(_slate, 7, 0, '.....2 ....2. ....23 ...2.. .22... 2.2... ..3... ..3...')
    out['ruined_casing_rusted'].stamp(_oxide, 6, 0, '2222211.. ..22121.. ..32.22.. ...2..2.. ......2.. ......3..')
    out['ruin_debris_chimney'].stamp(_iron, 6, 0, '2211112223 ..2222122. ...22332.. ......2...')
    out['ruin_debris_sleeper'].box(_iron[1], 3, 0, 3, 16)
    out['ruin_debris_sleeper'].box(_iron[4], 3, 0, 1, 16)
    out['ruin_debris_rivet_plate'].stamp(_iron, 0, 8, '120.... 2330... 23430.. 233430. 1233420 1123420 0112342 0011234')
    out['ruined_casing_sooted'].stamp(_slate, 2, 9, '...2......2. ..222...222. 221112221122 111111111111 111001110011')
    out['ruined_casing_porcelain'].stamp(_steel, 1, 1, '4555544 54..... 4...... 4......')
    out['ruins_rootwood_archive'].stamp(_brass, 1, 2, '01222222222210 04555123313340 02334112311230 00000000000000')
    for name, p in [('ruin_debris_pipe', _oxide), ('ruins_pressure_pipe', _steel), ('ruins_cast_iron_pillar', _iron)]:
        t = out[name] = Tile(p[1])
        if name == 'ruins_cast_iron_pillar':
            for x, shade in enumerate((1, 2, 3, 4, 3, 3, 2, 1, 2, 3, 3, 3, 2, 2, 1, 1)):
                t.box(p[shade], x, 0, 1, 16)
            t.stamp(_oxide, 12, 9, '..22 .212 .22. .2.. 22..')
        else:
            for x in (0, 8):
                pipe(t, p, x, 0, 16)
    t = out['ruins_pressure_gauge'] = plate()
    dial(t, 3, 3)
    t = out['ruins_steam_valve'] = plate()
    t.oval(_wine[3], 2, 2, 12, 12, _iron[0])
    t.oval(_iron[1], 4, 4, 8, 8, _wine[5])
    t.box(_wine[3], 7, 3, 2, 10)
    t.box(_wine[3], 3, 7, 10, 2)
    t.box(_brass[4], 6, 6, 4, 4, _brass[1])
    t = out['ruins_foundry_nameplate'] = plate()
    bevel(t, _brass, 2, 3, 12, 10)
    t.stamp(_brass, 4, 5, '55555.55 11111111 ........ 445.4444 323.4432 11111111')
    t = out['ruins_suspended_chain'] = Tile()
    for y in (-4, 4, 12):
        t.stamp(_iron, 5, y, '.4542. 52..31 42..31 42..21 43..21 .3221. ..41.. ..41..')
    t = out['ruins_patina_window'] = Tile()
    bevel(t, _patina, 0, 0, 16, 16)
    t.box(clear, 2, 2, 12, 12)
    t.line(_steel[5], 2, 6, 6, 2)
    t.line(_steel[4], 11, 13, 13, 11)
    t.box(_patina[2], 7, 1, 2, 14)
    t.box(_brass[4], 6, 6, 4, 4, _patina[1])
    t = out['ruins_iron_catwalk_fence'] = Tile()
    for y in (2, 10):
        t.box(_iron[1], 0, y, 16, 3)
        t.box(_iron[4], 0, y, 16, 1)
    for x in (1, 13):
        t.box(_iron[2], x, 0, 2, 16)
        t.box(_iron[4], x, 0, 1, 16)
    return out


def workshop():
    out = {}
    # Preserve legacy face keys: each has an orientation table in RemasterBlocks.
    t = out['843c2f1bfeea551d'] = plate()
    t.stamp(_steel, 1, 3, '2.. 32. 24. 2..')
    for key, w, h, p in [('44b49a3fad54b92a', 8, 8, _steel), ('360db043f98417fe', 16, 4, _patina)]:
        t = out[key] = Tile(_iron[0])
        for x in range(0, 16, w):
            for y in range(0, 16, h):
                bevel(t, p, x, y, w, h)
                xx, yy = x+w//2-2, y+h//2-1
                t.box(_iron[0], xx, yy, 5, 2)
                t.box(_brass[4], xx, yy, 4, 1)
                t.box(_brass[5], xx, yy, 1, 1)
                if h == 4:
                    t.box(_bone[3], 2, yy, 3, 1)
    t = out['2f595d35254e38eb'] = plate(_cedar)
    t.box(_bone[3], 3, 3, 10, 10, _bone[1])
    t.stamp(_iron, 4, 4, '..0000.. .011110. .021110. .022110. ..0110.. ..0110.. .011110. .022220.')
    for name in ['6b397a56352c5001', '8c5699ab901745c7']:
        t = out[name] = board()
        t.box(None, 0, 0, 16, 16, _cedar[0])
        if name.startswith('6b39'):
            for offset in (1, -1):
                t.line(_cedar[0], 1, 7+6*offset, 14, 7-6*offset, width=4)
                t.line(_cedar[4], 1, 7+6*offset, 14, 7-6*offset, width=2)
        else:
            t.box(_iron[2], 1, 1, 2, 14)
            t.box(_iron[2], 13, 1, 2, 14)
        bolts(t, _iron, 1)
    t = out['1a61b0ae0664483a'] = plate(_patina)
    dial(t, 1, 1)
    t.stamp(_amber, 11, 3, '01 01 01 01 45 34 23 12')
    t.stamp(_brass, 3, 12, '540540540 210210210')
    out['fe7e76f56cd26c3e'] = shingles(_iron)
    bolts(out['fe7e76f56cd26c3e'])
    for key, vertical in [('d0986dd9badbfb6a', False), ('d0e7eba6f07bef52', True)]:
        t = out[key] = plate()
        t.box(_iron[0], 2, 2, 12, 12)
        for i in range(2, 14, 3):
            if vertical:
                t.box(_steel[4], i, 2, 1, 12)
                t.box(_steel[2], i+1, 2, 1, 12)
            else:
                t.box(_iron[4], 2, i, 12, 1)
                t.box(_iron[2], 2, i+1, 12, 1)
    t = out['b9cfe3542aece14c'] = plate()
    for y in (3, 7):
        for x in (2, 6, 10):
            t.stamp(_slate, x, y, '.32. 3210 1100 0000')
    t.box(_oxide[2], 1, 10, 14, 4, _oxide[4])
    bolts(t)
    t = out['aa7d0b96068d1cea'] = plate()
    for i in range(1, 7):
        t.oval(_oxide[2+i%2], i, i, 16-2*i, 16-2*i, _oxide[2] if i % 2 else _oxide[4])
    t.box(_iron[0], 6, 6, 4, 4, _brass[4])
    t = out['9ba1eb1797f056ca'] = plate(_steel)
    for y in (3, 10):
        t.box(_iron[0], 0, y, 16, 4)
        t.box(_brass[2], 0, y, 16, 3)
        t.box(_brass[4], 0, y, 16, 1)
    bolts(t, _brass, 3)
    t = out['263bfab37982b3e4'] = plate()
    t.oval(_iron[2], 2, 2, 12, 12, _brass[4])
    t.box(_iron[1], 3, 5, 10, 6, _iron[0])
    t.line(_steel[5], 5, 8, 10, 8)
    t = out['37f6ce2baf63efce'] = plate(_oxide)
    t.box(_iron[0], 2, 2, 12, 12)
    pipe(t, _steel, 4, 2, 7)
    t.box(_brass[3], 2, 11, 12, 3, _brass[1])
    t = out['4d5dd51ea345de8e'] = grate(_iron, _iron[1])
    out['23ae657536306a2d'] = Tile()
    for x, y in [(0, 0), (2, -1), (0, 8)]:
        out['23ae657536306a2d'].line(_bone[3 if x else 2], x, y+12, x+4, y+9, x+6, y+4, x+15, y)
    out['74fb70069258fb55'] = grate(_steel, _iron[0])
    out['628f9a3214506ed0'] = brick(_slate, 4, 16)
    out['a3849c3a31eda8b8'] = brick(_slate, 8, 8, 4)
    out['a726e839311f5722'] = grate(_oxide, _iron[0])
    for front, side, p in [('fa2b19cd3445496c', '3674e63854fe8305', _wine),
                           ('9ebbc32271bbe8b4', '6207287faec0b540', _aqua),
                           ('8c4abb089b47ad2f', '1e9b96e8ec263b65', _amber)]:
        t = out[front] = plate()
        t.oval(_iron[0], 2, 2, 12, 12, p[2])
        t.stamp(p, 4, 3, '...33... ..3443.. .34..43. 34.55.43 4.5665.4 4.5665.4 34.55.43 .34..43. ..3443.. ...33...')
        t = out[side] = grate(_iron, _iron[0])
        t.box(p[3], 6, 0, 1, 16)
        t.box(p[5], 6, 6, 1, 4)
        t.box(p[2], 10, 0, 1, 16)
    return {'remaster_'+key: t for key, t in out.items()}


def rock(p, dense=False, *, sand=False):
    # Interlocking beds of fine grains and larger split faces. No speckle pass.
    t = Tile(p[3])
    t.stamp(p, 0, 0, ('''
        3344333322333343 3333333223334443 2333323333344333 2233444333333332
        3233333333322233 3333443333223333 4433333343333334 3322233333344433
        3223333344333333 3333344333322333 3433333333223334 3333322333333443
        2333222333443333 3343333344333322 3444333333333333 3333334422333333''' if sand else '''
        3323334433332233 3233333322223343 2233443323344443 3344333223333433
        4333332333322234 3333223444223344 2222333343322333 2344333233333222
        3344332222344323 4333223333444334 3332333443333344 3322333332223333
        2233433222334443 2333332244333332 3344433334333222 3333333443332333'''))
    if dense:
        for x, y, motif in [(1, 3, '.44. 4322 .21.'), (11, 1, '.54 432 32.'),
                            (6, 9, '4443 .321'), (0, 12, '.43 22.'), (12, 13, '43. .22')]:
            t.stamp(p, x, y, motif)
    return t


def bark(p, width):
    if width == 8:
        # Long sections of smooth silvered bark, broken by short, weathered checks.
        layers = ramp('3f373e 473d42 514549 594d4d 635652 695b54 786a5f')
        t = Tile(layers[3])
        t.stamp(layers, 0, 0, '''
            3344233323343233 3334233433442223 2333224433431233 2343324323331243
            3443323322342344 3433123321443343 3333134432443343 3322234433333433
            3442344333223433 3452343333222433 3432233423322434 3322433433432344
            3323433324431233 4333421324432223 3344322433333233 3344233433343333''')
        return t
    # Overlapping plates of bark. Furrows taper and change course across the join.
    grain = ('''
        3234432234332243 3224332234323344 4323321343222344 4322312432233243
        3433124432343223 2432244332443322 3342233323433213 3323143323342124
        4223434212331244 3223443124332343 2324332244332322 2433322343323432
        3443223433224432 3343124432234322 3232243322343323 3234432233432243'''
        if width <= 5 else '''
        3343233432223433 3343333433224332 2322324433234333 3221324333334334
        4321233334433323 4332333234433223 3432332234332213 3433342133332133
        3433442132332443 3323443233344433 2333433223344323 2332333213433322
        4332233313433223 4433133344332333 3433243333223343 3343244432233443''')
    t = Tile(p[3])
    t.stamp(p, 0, 0, grain)
    # A torn ridge, callus or patch of exposed sapwood for each species.
    scars = {
        4: (8, 2, '..42. .4312 43223 32234 .134. .23..'),
        5: (1, 9, '..54 .443 4332 321. .2..'),
        6: (7, 6, '.432. 43223 32412 .231. ..2..'),
        7: (5, 2, '.23.. 21443 12432 .2332 ..32.'),
    }
    x, y, scar = scars[width]
    t.stamp(p, x, y, scar)
    return t


def rings(p):
    # A weathered, off-centre cut with open growth arcs. The cambium fades
    # into the corners so neighboring end-grain blocks share a quiet edge.
    t = Tile(p[3])
    t.stamp(p, 0, 0, '''
        3343333234333343 3433244444332233 3323455444443333 3444433333344433
        3433334344323432 3333444333433244 4333433443343334 3444344234433433
        3433433233433443 3343344444334433 4324433333344334 4333444433443334
        3443334444333433 3334233333444433 3433443333333323 3343333344433343''')
    return t


def canopy(p, kind, top):
    # Broad, upward-facing leaves on the crown, pendant pairs along the skirt.
    # Keep the recesses opaque. The in-world leaf colour is biome-multiplied.
    t = Tile(p[3])
    t.stamp(p, 0, 0, ('''
        3432233344432343 4322344432344433 3443454332233432 3332433213443323
        4322331344543223 3433322443332344 2454333244323453 2333421233234432
        4322323443243324 3433445433442323 2344323323321343 3343212234433454
        4322323433233434 5433434543222323 3323433332432243 4232133344434334''' if top else '''
        4332234323443344 4431345433443234 3432234323321233 2344333221334342
        3443422344454433 4332323443332234 3321344532223323 2233434321344322
        3445422323454323 3443324432233224 3332143433213344 2312343244323453
        3344322333214433 2345431344333322 2334433345432143 3323234323443234'''))
    # Each crown breaks its outer contour at different points.
    shoots = (
        ((3, 3, '.54. 4432 332. 21..'), (9, 9, '..43 .433 432. 32..')),
        ((1, 6, '5443. 43322 .321. ..2..'), (9, 1, '3454 .343 ..32')),
        ((6, 1, '.44. 4533 3432 .322'), (2, 10, '543. 3443 .342 ..2.')),
        ((9, 6, '344. .343 .432 .32. .2..'), (4, 1, '443 343 232 32. 2..')),
        ((4, 4, '44... 3544. 23443 .2232 ...1.'), (10, 10, '...4. ..543 34432 4321. 32...')),
    )
    for x, y, bud in shoots[kind]:
        t.stamp(p, x, y, bud)
    return t


def sprout(p, variant):
    t = Tile()
    for x, y in ((1, 7), (4, 9), (8, 4), (11, 8), (14, 6)):
        top = y + (x*variant % 5) - 3
        end = 3 + x*2//3
        bend = (2 if x < 8 else -2) if variant % 2 else -1
        t.line(p[2], x, top+1, x+bend, top+3, end, 15, width=2)
        t.line(p[4], x, top, x+bend, top+3, end, 14)
        if variant >= 2 and x in (8, 14):
            t.stamp(p, x-1, top, '.5 54 43')
    t.stamp(p, 3, 10, '44......45 .43....44. ..43..43.. ...3232... ....32....')
    return t


def flower(p, variant):
    patina = ramp("252c2d 34413c 49554b 586c5a 74856a 93a283 bac0a5")
    amber = ramp("44312a 604434 815538 9b6948 b78a61 d5ad73 f5d4a1")
    t = Tile()
    t.line(patina[1], 7, 15, 8, 10, 7, 5, width=2)
    t.line(patina[4], 6, 15, 7, 10, 6, 5)
    t.stamp(patina, 1, 8, '.........454. 55......5432. .543...4321.. .4322.431.... ..322421..... ....32.......')
    heads = [
        '.4...5. 5344443 4524423 .45aa2. ..321.. ...1...',
        '...5... .45445. .54a43. 54aaa43 .34a32. .43234. ...2...',
        '..454.. .55544. 54aaa43 54aab42 43abb32 .43222. ..232..',
        '55...45 455.543 .44a43. ..ba2.. .54234. 443.233 32...22']
    t.stamp(p, 4, 1, heads[variant], a=amber[5], b=amber[2])
    return t


def nature():
    clay = ramp('392e30 514145 664f4b 775f55 896f60 9d806e b3987e')
    loam = ramp('292426 403535 534640 62544a 716359 89786a a08c78')
    meadow = ramp('393534 514939 665c44 7e7050 908260 a69674 bcae86')
    fern = ramp('28312f 374641 465951 566d5f 667d6c 7e9179 98a789')
    bog = ramp('222427 34352f 424337 515242 60644e 777a5c 8f9070')
    silt = ramp('443c38 5b5045 6f6554 837665 998c76 ada189 bfb295')
    sand = ramp('654f45 7e6652 958064 a69173 b7a082 ccb79b e0cfb3')
    chalk = ramp('706158 8e806d a79a83 b9ad94 cbbea7 dfceb7 f0e2cc')
    ash = ramp('393639 4b4848 5a5856 686663 767671 898982 9f9e94')
    shale = ramp('363335 4d4744 615a54 736c62 857c6f 99907f afaa94')
    peat = ramp('221e22 30282a 403635 4f433e 605146 746253 8a765f')
    leaf = ramp('58514b 726c60 94907f afa998 c1bca6 d4ceb7 eae0c8')
    mint = ramp('52544e 6c7569 88978b a3af9e bdc8b4 d8dac3 e7e7cc')
    jade = ramp('50595b 778789 97a9a7 b0beb8 c6d0c1 dbe0cf e9ead6')
    out = {}
    for i, (name, surface, soil) in enumerate([('steppe', meadow, clay), ('forest', fern, loam),
                                               ('wastes', sand, silt), ('swamp', bog, peat),
                                               ('surface_rust', leaf, loam)]):
        top = rock(surface, sand=True)
        if name != 'wastes':
            for j, (x, y) in enumerate(((2, 0), (9, 4), (0, 8), (6, 11), (12, 12), (4, 6), (12, 1))):
                blades = ('4.5. .432 ..2.', '5.44 343. .2..', '44.4 332. 22..')
                top.stamp(surface, x, y, blades[(i+j) % 3])
        side = rock(soil)
        side.box(surface[3], 0, 0, 16, 3)
        side.stamp(surface, 0, 1, '''
            4433333443344443 3332444333334333 3322333322433323 223.3223.2322322
            12..22.2..2..2.1 ....1..1.....1..''')
        base = rock(soil, name != 'wastes')
        if name == 'surface_rust':
            out.update(surface_rust_grass=top, surface_rust_grass_side=side, surface_rust_dirt=rock(loam))
        else:
            out[name+'_top'], out[name+'_top_side'], out[name+'_base'] = top, side, base
    # Loose sediment needs a distinct silhouette beside solid stone and packed dunes.
    # Rounded pebbles catch a narrow, pale rim. Dark interstices stay below the waterline.
    gravel = ramp('403f40 54504d 655f5a 777069 8b8479 a19a89 b2ad9c')
    bed = Tile(gravel[2])
    bed.stamp(gravel, 0, 0, '''
        3323213423323443 3234532244333433 2234323433322222 3122233222134423
        4344321344333324 4333223433232233 3212433322234432 2334432235233321
        3323322333212443 4432213444223433 3323443333442223 1234322134321442
        3233244323214433 4344233322433334 3433322344432244 2332234323321233''')
    grit = ramp('504340 705d50 85705c 947e67 a38c74 b49c84 cbb798')
    drift = Tile(grit[3])
    drift.stamp(grit, 0, 0, '''
        4332333432234334 3233432324332233 3332254334233432 2344332233343232
        3332343344233223 4233322433332344 3422433323344333 2333432343333223
        3332323422234543 3433333324433322 3422354333223433 3323433234432233
        4533323433223344 3332443333433223 2343322433324332 3323433332233233''')
    out.update(stone=rock(ash), surface_rust_sand=rock(meadow, True, sand=True),
               surface_rust_stone=rock(shale), surface_rust_peat=rock(peat),
               surface_rust_clay=rock(clay), silica_sand=rock(chalk, sand=True), coarse_sand=drift,
               river_gravel=bed)

    # Violet in the zenith bark belongs to the shade. Its cut wood retains a warmer grey heart.
    timber = (
        ('rust', '2b2527 413535 53413b 634f46 77604f 8c7361 a48b74', leaf),
        ('copper', '252729 353c3a 455049 545f52 677061 7d8573 969d83', mint),
        ('brass', '302929 493c32 5d5040 72634d 88765b 9e8768 b69d7a', leaf),
        ('marsh', '272528 363131 443e36 524b3f 655c4b 776e57 8e8267', mint),
        ('zenith', '2d282d 40363d 4c4145 594d4d 695a54 796a61 8a796c', jade),
    )
    checks = ((2, 1, '2.. .2. .32'), (12, 2, '..2 .23 2..'), (2, 10, '..2 .23 2..'),
              (4, 12, '.32 .2. 2..'), (11, 9, '3.. .3. .24 ..3'))
    for i, (name, shades, foliage) in enumerate(timber):
        p = ramp(shades)
        out[name+'_log_side'] = bark(p, i + 4)
        end = rings(p[1:] if i < 4 else ramp('3c343a 4d4246 625658 6d5f5a 796a63 89796f ab9887'))
        x, y, crack = checks[i]
        end.stamp(p, x, y, crack)
        out[name+'_log_top'] = end
        if i == 0:
            out['rust_leaves'] = canopy(foliage, i, 0)
        else:
            for suffix in ('side', 'top'):
                key = ('jade' if i == 4 else name) + '_leaves_' + suffix
                out[key] = canopy(foliage, i, int(suffix == 'top'))
    # The crossed wetland tufts inherit the full biome grass tint (0x4A5732 in the swamp).
    sedge = ramp('595555 766e66 928e80 b5b5a1 d5d9bd e9e7c7 f4eed6')
    for i, key in enumerate(('rust', 'copper', 'sedge', 'bristle')):
        out['tuft_'+key] = sprout((leaf, mint, sedge, meadow)[i], i)
    petals = ('382c2f 593c40 754b49 935c53 ae7764 c59379 e0b79b',
              '213234 324746 426365 54817d 74a198 9cbaac d5dfcb',
              '493636 634837 876443 a78155 c6a06b ddbe88 ecd9b0',
              '2d2835 403a50 554e67 6b6280 887e99 a99fad cbc6c4')
    for i, key in enumerate(('rust', 'patina', 'brass', 'marsh')):
        out['flower_'+key] = flower(ramp(petals[i]), i)
    return {'prosperity_'+key: t for key, t in out.items()}


def court():
    # Dressed by hand. The cut ends and the long fibres have different finishes.
    def cut(palette, rows, **inlays):
        tile = Tile()
        assert len(rows.split()) == 16 and all(len(row) == 16 for row in rows.split())
        tile.stamp(palette, 0, 0, rows, **inlays)
        return tile

    # Water-polished heartwood. Interrupted fibre bands and two short rubbed checks.
    polished = ramp('4d423b 51463f 554a42 594e46 5d5249 61564c 65594f 695d52 6d6055 716559')
    heart = cut(polished, """
        4445555444443344
        2333444443222222
        5566565544454555
        4444333444556654
        5664542655444445
        3333223644443333
        6666655555445556
        4455555666544444
        2223333444443322
        4555556665555444
        4433344444443544
        5566665544333655
        4444444445655654
        3334432222233333
        5544444555556665
        3455655444444433""")

    # The framing timbers run upright. A dark check forks towards the bark edge.
    hazel = ramp('251f1e 332b28 3c3330 443a35 4c413b 544840 5c5047 66594f 756659')
    crown = cut(hazel, """
        4433565432344554
        5333455423344555
        5332455323444555
        4323454315344454
        4334543315333454
        3445543224333443
        3445432333443343
        3445432444353433
        3446323445344333
        3446224355444333
        4345324454344434
        4345423543345444
        4335533543355444
        4434544432355434
        4433545432454434
        4433555432444444""")
    # A narrow, rubbed brass spline sits flush with the sapwood. Its gilding has worn through.
    brass = ramp('35332f 494338 625849 796a53 918164 b09e79 c7b996')
    marrow = ramp('423934 4b4039 51473f 584d45 5e534a 65594e 6c5e52 73675b 7b6e61 877a6b')
    oath = cut(marrow, """
        5657754344543335
        5567754334554435
        5567643345565545
        5657643356665445
        6556543456654346
        6645534566653456
        6545534666543456
        5546444665443355
        4556445654433444
        4556535543345444
        5456545443455545
        5456554434556545
        5546654334566445
        6546764334555446
        6557765334454336
        5657755334443335""")
    oath.stamp(brass, 1, 0, """
        14. 13. 24. 25. 14. 13. 12. 1.. 22. 23. 24. 24. 15. 14. 13. 14.""")
    stone = ramp('26292a 343738 414443 4c504e 565955 62655e 70726a 82847a 97968a')
    # Staggered joints, fractured bedding, and one chipped corner catching light from above.
    root = cut(stone, """
        5555443226454445
        5444433225655555
        4444333225555564
        3333442214556443
        3344543114554333
        4444433223443334
        3222222112332223
        1111111011111111
        7666655556555542
        5555544444445431
        5554443333454431
        5444333444554432
        4433344555443432
        4334555444333332
        3223333333222221
        1111111111111110""")
    copper = ramp('242c2c 343f3d 3d4c49 465955 516460 5c7169 70837a 88968a a2ac9c')
    # Lapped copper sheets with a broken line of solder, not a repeated medallion.
    mosaic = cut(copper, """
        6544432236754456
        5554322236544555
        4543332125445554
        4433432124555544
        4344421125554444
        3455331125544433
        3322221014333333
        1211110111221111
        6532655555667656
        5422654455665555
        5322544556544445
        4322545565433444
        4222455654334554
        3222556543345443
        3222444333333333
        2111222111111122""")
    mosaic.stamp(brass, 0, 7, '2334321.....2233')
    mosaic.stamp(brass, 7, 1, '.3 .4 .3 .2 1. 1.')
    # Two recessed lights share a single oxidised frame. A cast shadow cools the lower panes.
    glass = ramp('51483b 726550 8a785d a78e69 bea882 d2bd97 e5d4b3 f3e6cb fff5df fffcf1')
    lattice = cut(copper, """
        2223334333332221
        2677776666655541
        2644443333333211
        2631111111111210
        2531222222221210
        2531222222221210
        2431222222221210
        2431222222221210
        2431222222221210
        2431222222221210
        2431222222221210
        2531222222221210
        2431111111111210
        2422222222222210
        2333333322222110
        1100000111111111""")
    lattice.stamp(glass, 3, 3, """
        1233122331 2467245762 3688358873 4789359974 4789359974
        4789359874 3688258863 2567136752 1446124531 0122012210""")
    lattice.stamp(brass, 7, 2, '54 43 33 32 43 54 43 32 32 21 32 43')
    # Fronds taper to single pixels. The shaded rhachis remains visible against pale masonry.
    moss = ramp('24312f 303e3b 394d46 455950 53685b 64786a 788b76 929e84 aeb49a')
    fern = cut(moss, """
        ..........7.....
        .........64.....
        ......7.651..6..
        ......6331..64..
        ...6..541.7542..
        ...65243.552....
        .6..6432652..65.
        .65.35242..6542.
        ..542433.65421..
        ...354425421....
        .65..3231...65..
        ..753333.76541..
        ...542226432....
        .....33321......
        ......321.......
        .......1........""")
    petal = ramp('3c3935 554f46 716757 95866d b6a88c d3cab1 e7dfcb f5efdf')
    flower = cut(moss, """
        ................
        .........w......
        ......ww.qr.....
        ......rqkqr.....
        .......qksrr....
        ......wrsr......
        .......42...w...
        .......32..rqs..
        ....7...3..rr...
        ....64..4.32....
        .....64.233..6..
        .....53233.654..
        ......2236552...
        .......23421....
        .......321......
        .......21.......""", w=petal[7], q=petal[6], r=petal[4], k=brass[5], s=petal[2])
    vine = cut(moss, """
        ...32......3....
        ...42.....32....
        ..642.....42....
        .6532...653255..
        .52.34..54.243..
        ....3254...322..
        ....242....31...
        .....3.....32...
        ...653.....43...
        ..5522....64356.
        ..42.3....52.43.
        .....355...32...
        ....3234....2...
        ....42.2....3...
        ...32......32...
        ...32......42...""")
    return dict(royal_heartwood=heart, royal_crownwood=crown, royal_oathwood=oath,
                royal_rootstone=root, royal_patina_mosaic=mosaic, royal_amber_lattice=lattice,
                royal_crown_fern=fern, royal_oath_flower=flower, royal_hanging_vine=vine)


# Opaque greyscale plates are tinted by GT. The original abyssal lake and its bucket stay outside this bake.
RIPPLES = '''
    3333333322233333 3332222223333344 2222333333444443 3333344444455333
    4444443333333334 4333333322223334 3332222223333333 3333344554433333
    3344444333333333 4443333333223344 3333322222333333 3322233333334433
    3333333344444333 3344444443333333 4443333333322244 3333333332223333'''
MIST = '''
    3333455532222333 3344554322333333 3454322223455443 3432223344443333
    3332234433222223 2233343222333322 2233332233444432 3332222344555433
    4333333455433344 4444444433322344 3344443322223333 3333332223444433
    2233333345543322 2234444444322232 3334554433222333 3344444322222333'''
OIL = '''
    3333322222333333 3332222223333333 3222233344443333 2223344455544332
    2233443333443322 2334433222233322 3344332222223333 3443322233333333
    3433222334444433 3333223344554333 3333333444443333 4333334444433344
    4444444443333444 3444444333333333 3333333322223333 3333332222222333'''


def fluids():
    names = 'abyssal_obsession metalgrit sanzu_residual_steam thickgrease umbralmire wastesigh withered_breath'.split()
    names.extend('gtsr_industrial_'+name for name in '''
        acid_mineral_liquor active_fungal_suspension aromatic_conversion_feed carbon_heavy_liquor
        clarified_fungal_liquor cleaned_withered_feed crude_krypton crude_native_fluorine crude_neon
        crude_xenon desulfurized_grease electrothermal_heavy_crack electrothermal_light_crack
        fungal_conversion_liquor grease_aromatic_cut grease_bioorganic_fraction grease_heavy_cut
        grease_light_cut grease_oxygenate_cut grit_indium_solution grit_indium_waste_liquor heated_grease_r3
        homogenized_mire_r3 mire_alcohol_fraction mire_ammonium_fraction native_acid_condensate
        native_acid_cut native_chlorine_fraction native_coolant_polyol native_fluorine_fraction
        native_hcl_fraction native_hf_fraction native_mixed_acids native_rare_liquor native_sanzu_hydrogen
        pgm_native_concentrate prosperity_obsession prosperity_reminiscence radioactive_native_concentrate
        rare_nonmetal_native_concentrate rare_resource_liquor rareearth_native_concentrate
        reformed_aromatic_feed sanzu_condensate_r3 sanzu_mineral_liquor sanzu_organic_fraction
        tantalite_native_concentrate vegetal_aqueous_fraction washed_mire_r3 washed_sanzu
        wet_captured_metalgrit withered_bulk_air withered_carbon_fraction withered_condensate_r3
        withered_hydrogen_cut withered_noble_fraction withered_trace_nobles
    '''.split())
    out = {}
    for i, key in enumerate(sorted(names)):
        # Preserve the other fluids' atlas positions and phase offsets.
        if key == 'abyssal_obsession':
            continue
        name = key.removeprefix('gtsr_industrial_')
        if any(word in name for word in ('grease', 'heavy', 'aromatic', 'mire', 'fungal', 'concentrate')):
            rows = OIL
        elif any(word in name for word in ('crude', 'air', 'noble', 'hydrogen', 'steam', 'breath',
                                           'grit', 'sigh', 'chlorine', 'fluorine', 'crack', 'fraction')):
            rows = MIST
        else:
            rows = RIPPLES
        palette = [(lum,)*3 for lum in (96, 120, 151+i%5*5, 193+i%4*3, 223, 249)]
        t = Tile()
        t.stamp(palette, 0, 0, rows)
        out['fluids/prosperity/'+key] = ImageChops.offset(t.draw(), i % 8, i//8)
    return out


def instruments():
    out = {}
    for survey in (False, True):
        t = out['lore/future_city_address_witness' if survey else 'spacetime_anchor_beacon'] = Tile()
        ring = brass if survey else steel
        t.oval(ring[2], 0, 0, 16, 16, iron[0])
        t.oval(ring[4], 1, 1, 14, 14, ring[3])
        t.oval(indigo[0], 2, 2, 12, 12, ring[1])
        t.oval(indigo[1], 3, 3, 10, 10)
        t.stamp(ring, 1, 1, '...56666...... ..65.......... .65........... 65............ 5.............')
        for x, y in [(1, 7), (7, 1), (13, 7), (7, 13)]:
            t.box(brass[5] if survey else aqua[5], x, y, 2, 2)
        if survey:
            # The survey sprite rotates a 10px disc. Its red tip must begin at NE.
            t.stamp(wine, 4, 4, '.......5 .....554 ....643. ...6433. ..dba... .cba.... .ba..... a.......',
                    a=steel[3], b=steel[5], c=steel[6], d=brass[6])
            t.box(brass[5], 7, 7, 2, 2)
        else:
            t.stamp(aqua, 3, 3, '...2..2... ..2....2.. .2......2. 2........2 .......... .......... 2........2 .2......2. ..2....2.. ...2..2...')
    t = out['spacetime_anchor_beacon_needle'] = Tile()
    t.stamp(wine, 6, 3, '.54. .53. .64. 5643 6aa3 bcc1 .cd. .cd. .bd. .bd.',
            a=brass[6], b=steel[5], c=steel[4], d=steel[2])
    return out


def relics():
    out = {}

    def icon(key, p, rows, **inks):
        t = out[key] = Tile()
        pixels = rows.split()
        w, h = max(map(len, pixels)), len(pixels)
        if max(w, h) > 16:
            raise ValueError(key)
        t.stamp(p, (16-w)//2, (16-h)//2, rows, **inks)

    def witness(key, p, rows, **inks):
        icon('future_'+key+'_witness', p, rows, **inks)

    icon('history', cedar, '''
        ...0000000000. ..066655554430 .0654444443320 05443333333220 0433222aa22210
        043212abba2110 04322abccba210 043222abba2210 0432222aa22210 04322222222110
        04444444443310 01111111111100 0dddeeeeeee10. 0233333333220. .00000000000..''',
         a=brass[3], b=brass[5], c=aqua[5], d=bone[5], e=bone[3])
    icon('old_crown', brass, '''
        ......0....... .....060...... .0...0650...0. 060.055430.050 056055aa430540
        04554abba44530 .04543aa34430. .043333333320. .056554443330. ..0122222210..
        ...00000000...''', a=aqua[3], b=aqua[5])
    icon('switchyard_key', brass, '''
        ........0000.. .......056540. ......0543240. ......040.030. ......0533240.
        .....0555440.. ....0553000... ...05530...... ..05530....... .055330.......
        05530320...... 0430000....... .00...........''')
    icon('brass_chronicle', brass, '''
        ....0000000.. ..0056665540. .05655443330. 054443333320. 043111113320.
        043444443220. 043111132220. 043444333220. 043111332220. 043333322210.
        033222211100. 0111111000... .000000......''')
    icon('oath_fragment', brass, '''
        .......000... .....005540.. ...00555430.. ..05553330... .05533aa330..
        05433abba320. 0433abccba320 02333abba320. .02333aa320.. .002233320...
        ...011320.... ......00.....''', a=patina[2], b=patina[4], c=patina[6])
    icon('broken_edict', bone, '''
        .0000000000.. 065555555540. 054443333340. 043222223340. 043333333320.
        04322222230.. 0433333300... 04322230.00.. 0433000.0540. 0300..005430.
        .0...05aaa30. .....04aba20. ......0aaa0.. .......000...''', a=wine[3], b=wine[5])
    icon('patina_seal', patina, '''
        ....00000.... ...0565440... ..055443320.. ..054333220.. ...0433220...
        ...043320.... ..05543320... .0555443320.. 054443333220. 011111111110.
        0aabbbbbbaa0. 0cccccccccc0. .0000000000..''', a=brass[5], b=brass[4], c=wine[3])
    icon('sigh_glass', steel, '''
        .....000000.. ...006655540. ..0655aaab30. .065aaabbc30. .05aabbbcc30.
        .04abbbccc20. .04bbbccca20. .04bbccca320. .03bcccaa20.. .03ccaa320...
        .03343220.... ..011100..... ...000.......''', a=steel[5], b=steel[3], c=steel[2])
    icon('mire_memory', brass, '''
        ....0000... ...056540.. ..05665430. .056554430. .0654a4430. 0654aab4320
        0544abb4320 0444aba4320 03443a43320 02333333210 .022332210. ..0111100..
        ....000....''', a=patina[1], b=patina[4])
    icon('royal_sap', patina, '''
        ....00.... ....060... ...0650... ...0540... ..054430.. .0554430.. .06543320.
        0565433320 0654333320 0543334420 0433345420 .02333320. ..011110.. ....00....''')
    icon('causal_fragment', indigo, '''
        .........00... ...0....040... ..040..0430... ..030.0430..0. ..0230a30..030
        .0023aba00330. 0433abcba330.. .0233aba3320.. ..0033a3300... .043032230....
        .030.0230.0... .00...030..... .......0......''',
         a=wine[3], b=wine[5], c=amber[6])
    icon('cracked_sighting_lens', steel, '''
        ...00000...... ..0566550..... .065443330.... 0544ba33320... 0543a333220...
        04433a32220... 043333a2220... .0332a2220.... ..022221a30... ...00000ab30..
        ........0ab30. .........0ab30 ..........0330 ...........00.''', a=steel[0], b=brass[5])
    icon('sealed_archive_tube', brass, '''
        .........000.. ........05650. .......0544350 ......0cca3330 .....0cbba330.
        ....0cbbba00.. ...0cbbba0.... ..05bbba0..... .0554ba0...... 0554330.......
        043330........ .0000.........''', a=cedar[1], b=cedar[3], c=cedar[5])
    icon('pump_valve_core', steel, '''
        ....00000.... ...0655440... ...0443320... ...0433220... ..055443320..
        .05443332220. 05aaabbbbba30 0433322233320 0233333333220 .01111111110.
        .0ccccccccc0. ..000000000..''', a=brass[5], b=brass[3], c=wine[3])
    for key, p, q in [('resonant_clapper', brass, steel), ('future_sound_witness', indigo, aqua)]:
        icon(key, p, '''
            .........000. ........0aa0. .......0ab0.. ......0ab0... .....0ab0....
            ....0ab0..... ...05650..... ..0565430.... .05544320.... 065544320....
            05443320..... 0333320...... .00000.......''', a=q[5], b=q[3])
    icon('mire_sounding_weight', steel, '''
        ....000.... ...0aa30... ...0a030... ...04320... ....030.... ...05430...
        ..0544320.. .056443320. 05443333220 04333332220 .033332220. ..0222210..
        ...01110... ....000....''', a=brass[4])
    icon('cold_furnace_ember', slate, '''
        .....00.... ....0530... ..005430... .05433300.. 0543322330. 04332a3220.
        0332aba2220 032abcb3220 0232aa22210 .022222110. ..0111100.. ...0000....''',
         a=wine[3], b=amber[3], c=amber[5])
    icon('foundry_heart_fragment', oxide, '''
        .....00..... ....0550.... ...054430... ..054aa430.. .054abba430. 054abccba430
        043abccba320 .03aaaaaa20. ..03302320.. ..020.010... ...0...0....''',
         a=amber[2], b=amber[4], c=amber[6])
    icon('heterogeneous_core', brass, '''
        ......00...... .....0550..... ....054430.... ...054aa430... ..054abba430..
        .054abccba430. 064abccccba430 054abccccba430 .034abccba430. ..034abba320..
        ...034aa320... ....033220.... .....0110..... ......00......''',
         a=aqua[2], b=aqua[4], c=aqua[6])

    # The armour follows each guardian's palette. Amber in the two foundry
    # pieces marks molten seams, while the hive's nectar sits under the shell.
    icon('furnace_plate', steel, '''
        .......000000. ....0006654430 ..005554aa3620 .0654b3a023210 0543320b344320
        043643ab433210 043210b3322110 .04343acb0120. .03a2031ba00.. .02bba32ab0...
        ..011acb0a0... ..0000b0.00... ......a0...... ......0.......''',
         a=amber[2], b=amber[4], c=amber[6])
    icon('overload_valve', brass, '''
        ....000000.... ...06555440... ...03333220... ....0abcc0.... .000055430000.
        06540aaabd0440 04330abbdc0320 03220bbdcc0220 .0000ccc11000. ...05300030...
        ...06554430... ....0abc20.... ....0abc20.... .....0000.....''',
         a=steel[6], b=steel[4], c=steel[2], d='#db4a30')
    icon('hive_shell', steel, '''
        .........000.. ......000a540. ....005564320. ...0a54432130. ..0544320a410.
        .054310554320. .04305543210.. 0530a4321bb0.. 0420431bbcd0.. 03031bbcd10...
        .012bcd100.... ..011100...... ...000........''', a=aqua[5], b=amber[2], c=amber[5], d=amber[3])
    icon('echo_sac', amber, '''
        .....00.00... ....0aa0ba0.. ...0b0ab00... ...00bcb0....
        ....0abcb0... ...0b6553b0.. ..0b654433b0. .0b6544433b0.
        .0b6443322b0. .0b54a3321b0. ..0b3aa21b0.. ...0bc11b0...
        ....0abb0.... .....000.....''', a=aqua[5], b=steel[3], c=aqua[2])
    regalia = ramp('231e2d 392739 59354a 88374e ab5368 da91a9 f5d8e7')
    icon('royal_scale', regalia, '''
        ..0000000000.. .0abbbbbbbbc0. .0b0b2222b0c0. .0cb543334bc0.
        .0b43222223c0. .0b3b2552b3c0. .0b23b66b32c0. .0c23b55b32c0.
        ..0b23bb32c0.. ..0c223322c0.. ...0b2112c0... ....0b11c0....
        .....0bc0..... ......00......''', a=brass[6], b=brass[5], c=brass[3])
    icon('silent_seal', regalia, '''
        .....0000..... ....0abbb0.... ....0bcbb0.... .....0bc0.....
        ...00abbc00... ..0abbbbbcc0.. .0bc111111cc0. .0b15b1a1b3c0.
        .0b14bbab13c0. .0b13bbb1b2c0. .0bc333122cc0. ..0bbbc1ccc0..
        ...02221220... ....000000....''', a=brass[6], b=brass[5], c=brass[3])
    icon('echo_flake', indigo, '''
        ..........00.. ..00.....0a0.. .0a30...0b30.. ..00...0b30...
        ......0a430... ....00b4320... ...0ab4320.00. ..0ba4320.0b0.
        .0b44320...0.. .033210..00... ..000...0c0... ........00....''',
         a=aqua[6], b=aqua[4], c=aqua[3])
    icon('solid_echo', indigo, '''
        ......00...... .....0a50..... ....0ab430.... ...0b513230...
        ..0b41aa1230.. .0a531ab21320. .05421bb21320. .0431cbbc1220.
        .032cbbbbc120. ..021cccc110.. ...02311210... ....03c210....
        .....0320..... ......00......''', a=aqua[6], b=aqua[4], c=aqua[2])

    icon('webbed_shuttle', cedar, '''
        ...........000 .........00550 ........055430 ......005ab30. .....055bba30.
        ...0055bba30.. ..0555bba30... .0555bba30.... .054bba30..... 0544aa30......
        0433300....... 01200......... 000...........''', a=steel[3], b=bone[5])
    icon('hive_memory_knot', patina, '''
        ...00...00... ..055000540.. .05554334430. 054aa444aa430 043a34443a320
        03443abb34420 .0344bcb4430. 05443bba34430 043a34443a320 034aa333aa320
        .03333222220. ..033000220.. ...00...00...''', a=brass[2], b=brass[4], c=brass[6])
    icon('sky_ritual_foil', brass, '''
        ......0...... .....060..... ....06540.... ...0653450... ..054a3a430..
        .054ab4ba430. 0653346433340 .043ab4ba320. ..043a3a320.. ...0433320...
        ....04320.... .....020..... ......0......''', a=indigo[1], b=indigo[3])
    # These stamped passes share a die. Only the brass eye, ink and insignia change.
    for key, p, motif in [
        ('bridge_pass', patina, '...4... ..444.. .4...4. 4.....4 4444444'),
        ('rail_repair_token', brass, '44...44 .4...4. 4444444 .4...4. 44...44'),
        ('shelter_workbadge', steel, '44.4444 44..... ...4444 4444444 44444..'),
        ('future_recovery_witness', oxide, '...4... ..44.4. .4...4. .4.44.. ...4...'),
        ('future_oath_witness', indigo, '...4... ..4.4.. .4.4.4. ..4.4.. ...4...')]:
        t = out[key] = Tile()
        bevel(t, p, 2, 2, 12, 13)
        t.box(brass[4], 6, 1, 4, 4, brass[1])
        t.box(iron[0], 7, 2, 2, 2)
        t.stamp(bone, 4, 6, motif)
        t.box(p[3], 4, 12, 8, 1)
    icon('trench_medic_badge', wine, '''
        ..00000000.. .0655555440. 054433333430 05433aa33330 04333aa33320
        043aaaaaa320 033aaaaaa320 03333aa33220 .0333aa3320. .0233333220.
        ..02233220.. ...022210... ....0110.... .....00.....''', a=bone[5])
    witness('pressure', brass, '''
        ....00000.... ...0655440... ..054333320.. ..043222320.. ...0433320...
        ....03320.... ...0544320... .00544433200. 0655544443330 0443333333220
        0111111111110 0aaabbbbbbaa0 .00000000000.''', a=wine[4], b=wine[3])
    witness('ash', bone, '''
        ....0000000.. ..0056555540. .06555444430. 054332233330. 043333333320.
        043222223320. 043333333320. 043222222320. 04333333a210. 0432222aa110.
        0433aa11000.. 03211000..... .000.........''', a=iron[1])
    witness('canal', patina, '''
        .........000.. ......0006540. ...0006554430. .005554443330. 0544433332220.
        0432222aa3320. 0433aaaabb3320 .04aabbbb33220 .043bbb333210. .03333221100..
        .0221100...... ..000.........''', a=bone[5], b=bone[3])
    witness('lens', steel, '''
        .....000..... ...0055500... ..055343330.. .05422422330. .042.040.020.
        052.0.a.0.320 05555aba44420 043.0.a.0.320 .032.040.020. .03222422220.
        ..032242220.. ...0022200... .....000.....''', a=wine[4], b=amber[6])
    witness('road', patina, '''
        .....000...... ....0aa30..... .0000aa0000... 055555444440.. 0433333bb3330.
        043bbbbbbb3320 0323333bb3220. 022222222210.. .0000aa0000... ....0aa0......
        ....0aa0...... ....0cc0...... .....00.......''', a=cedar[4], b=bone[5], c=cedar[2])
    witness('anchor', steel, '''
        .....0000..... ....056540.... ....040030.... ....043320.... ..0004540000..
        .055554444430. ..0004530000.. .....0430..... .0...0430...0. 050..0430..040
        05400443004330 .044444333320. ..0222222210.. ....000000....''')
    witness('city_return', steel, '''
        ........0000.. .......055540. ...000005a330. ..05554453330. ..04aa335a330.
        .004333353330. 0544aa335a330. 0434333353330. 0434aa335a330. 0434333353330.
        0bbbbbbbbbbb30 00000000000000''', a=amber[5], b=brass[3])
    witness('weft', indigo, '''
        .0000000000. 0aaaaaaaaaa0 .0565433430. .0444543430. .0434345430. .0543343540.
        .0445543430. .0454345430. .0543543540. .0435433430. .0544345430. .0403304400.
        .00.00.00...''', a=brass[4])
    return {'lore/'+key: t for key, t in out.items()}


def png(image):
    """Pick the smallest lossless PNG representation for each tile, including alpha."""
    def save(img, **kwargs):
        buf = io.BytesIO()
        img.save(buf, 'PNG', optimize=True, **kwargs)
        return buf.getvalue()

    pixels = [image.getpixel((x, y)) for y in range(image.height) for x in range(image.width)]
    palette = {c: i for i, c in enumerate(sorted(set(pixels), key=lambda c: (c[3], c[:3])))}
    options = []
    if len(palette) <= 256:
        indexed = Image.new('P', image.size)
        indexed.putpalette(bytes(v for c in palette for v in c[:3]))
        indexed.putdata([palette[c] for c in pixels])
        alpha = bytes(c[3] for c in palette if c[3] != 255)
        options.append(save(indexed, **({'transparency': alpha} if alpha else {})))
    opaque = all(c[3] == 255 for c in palette)
    # ImageIO maps TYPE_BYTE_GRAY samples from linear grey to sRGB. Keep even
    # greyscale fluids indexed or RGB so getRGB() preserves our authored values.
    options.append(save(image.convert('RGB') if opaque else image))
    raw = min(options, key=len)
    if Image.open(io.BytesIO(raw)).convert('RGBA').tobytes() != image.tobytes():
        raise ValueError('Lossy palette conversion')
    return raw


def bake(out):
    blocks = architecture() | workshop() | nature() | court()
    blocks['ruins_mire_reeds'] = sprout(ramp('282a26 363c30 505440 626851 747952 939869 b8b886'), 2)
    items = instruments() | relics()
    grey = fluids()
    sprites = {'blocks/'+name: tile.draw() for name, tile in blocks.items()}
    sprites.update({'items/'+name: tile.draw() for name, tile in items.items()})
    sprites.update({'blocks/'+name: img for name, img in grey.items()})
    if len(blocks) != 133 or len(items) != 48 or len(grey) != 63 or len(sprites) != 244:
        raise ValueError('Incomplete sprite set')
    atlas = Image.new('RGBA', (256, 256))
    receipt, files, unique = {}, {}, set()
    for slot, (key, image) in enumerate(sprites.items()):
        if image.size != (16, 16) or 'abyssal' in key.lower():
            raise ValueError('Unexpected sprite: '+key)
        atlas.paste(image, (slot % 16 * 16, slot // 16 * 16))
        path = key+'.png'
        digest = hashlib.sha256(image.tobytes()).digest()
        if digest in unique:
            raise ValueError('Duplicate sprite: '+key)
        unique.add(digest)
        if key.startswith('blocks/fluids/prosperity/'):
            r, g, b, a = image.split()
            if not r.tobytes() == g.tobytes() == b.tobytes() or a.getextrema() != (255, 255):
                raise ValueError('GT expects an opaque greyscale icon: '+key)
        files[path] = data = png(image)
        receipt[path] = dict(slot=slot, frames=1, bytes=len(data),
                             sha256=hashlib.sha256(data).hexdigest(), **tool.inspect(image))
    out.mkdir(parents=True, exist_ok=True)
    atlas.save(out/'atlas.png', optimize=True)
    atlas.resize((1536, 1536), Image.Resampling.NEAREST).save(out/'preview.png')
    (out/'receipt.json').write_text(json.dumps(receipt, indent=2)+'\n', encoding='utf8')
    return files


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true', help='Update the packaged sprites')
    parser.add_argument('--out', type=Path, default=ROOT/'build/prosperity-bake')
    args = parser.parse_args()
    files = bake(args.out)
    stale = []
    for path, data in files.items():
        dest = TEXTURES/path
        if not dest.is_file() or dest.read_bytes() != data:
            if args.write:
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(data)
            else:
                stale.append(path)
    if stale:
        raise SystemExit('Stale sprites: '+', '.join(stale))
    print(f'{len(files)} resources, {sum(map(len, files.values()))} bytes. Preview: {args.out}')
