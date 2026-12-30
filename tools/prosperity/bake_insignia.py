# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Stamp the ten elite badges from their rig pigments. One 11-pixel seal per identity."""
import argparse
import io
import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt

from bake_roster import RECIPES, PAINT
from rig_bake import ROOT, Finish


# From top to bottom, bit 10 is on the left. Raised centres are kept distinct even without colour.
DIES = {
    'di-01': ('iris',    [0x020, 0x0f8, 0x104, 0x212, 0x471, 0x7ff, 0x471, 0x242, 0x104, 0x0f8, 0x020]),
    'di-02': ('spiral',  [0x078, 0x182, 0x238, 0x244, 0x492, 0x4b2, 0x482, 0x244, 0x238, 0x100, 0x0fc]),
    'di-04': ('talon',   [0x000, 0x212, 0x319, 0x319, 0x632, 0x632, 0x464, 0x0cc, 0x198, 0x310, 0x200]),
    'di-05': ('web',     [0x421, 0x222, 0x1fc, 0x124, 0x0a8, 0x7ff, 0x0a8, 0x124, 0x1fc, 0x222, 0x421]),
    'di-07': ('brood',   [0x020, 0x050, 0x050, 0x020, 0x000, 0x108, 0x294, 0x294, 0x108, 0x070, 0x020]),
    'di-08': ('needle',  [0x007, 0x003, 0x045, 0x048, 0x1f0, 0x020, 0x3c0, 0x280, 0x100, 0x200, 0x400]),
    'di-10': ('mirror',  [0x1fc, 0x272, 0x232, 0x232, 0x222, 0x222, 0x222, 0x124, 0x0a8, 0x050, 0x020]),
    'di-11': ('bolt',    [0x018, 0x030, 0x064, 0x0c8, 0x1d0, 0x3fc, 0x05c, 0x098, 0x130, 0x060, 0x040]),
    'di-12': ('fin',     [0x000, 0x020, 0x471, 0x6fb, 0x3de, 0x1ac, 0x0a8, 0x020, 0x020, 0x010, 0x008]),
    'di-13': ('chime',   [0x020, 0x0f8, 0x104, 0x104, 0x104, 0x104, 0x104, 0x202, 0x7ff, 0x020, 0x070]),
}


def badge(code, rows):
    pigment = PAINT | RECIPES[code][2]
    metal = 'gilt' if code in ('di-10', 'di-13') else 'scale'
    finish = Finish(dict(ink='171420', rail='554852', rim=pigment[metal], inlay=pigment['lamp']),
                    emissive=[], polish=['rim', 'rail'], contact=-20)
    y, x = np.indices((40, 256))
    u = np.minimum(x, 255 - x)
    dx, dy = abs(u - 18), abs(y - 17)
    relief = np.zeros(y.shape)
    mat = np.zeros_like(x)

    def stamp(mask, color, height):
        mat[mask] = color
        relief[mask] = height

    # An unbroken clear slot for the actual health and the numerical multiplier.
    stamp((u >= 22) & (dy <= 8), 0, 1)
    stamp((u >= 22) & (dy == 7), 2, 3)
    stamp((u >= 24) & (dy == 6), 1, 2)
    stamp((u > 35) & (u < 120) & (dy == 7) & ((u % 21) < 2), 1, 1)
    stamp((u >= 32) & (dy <= 5), 0, 0)
    stamp((u >= 30) & (u <= 32) & (dy <= 7), 1, 2)
    stamp((u >= 32) & (u <= 37) & (dy == 9), 3, 2)

    # Pairs of rivets on the rolled lip encode the same field number as the model.
    mask = (dx <= 11) & (dy <= 13) & (dx + dy <= 18)
    stamp((dx + dy <= 14) | mask, 0, 1)
    stamp((dx <= 10) & (dy <= 12) & (dx + dy <= 17), 2, 3)
    stamp((dx <= 9) & (dy <= 11) & (dx + dy <= 15), 1, 2)
    stamp((dx <= 8) & (dy <= 9) & (dx + dy <= 13), 0, 1)
    stamp((dx == 0) & (dy == 11), 3, 3)
    stamp((u < 8) & (dx + dy <= 15), 2, 2)
    stamp((u < 6) & (dx + dy <= 14), 3, 3)
    for bit in range(4):
        if int(code[-2:]) & (1 << bit):
            rivet = dx == (2 * bit + 1)
            stamp(rivet & (dy >= 11) & (dy <= 14), 2, 3)
            stamp(rivet & (dy == 14), 3, 3)
    for i, bits in enumerate(rows):
        stamp((y == 12 + i) & (dx <= 5) & ((bits >> np.clip(23 - u, 0, 11)) & 1 != 0), 3, 2.5)

    sy, sx = np.gradient(relief)
    normals = np.stack([-sx, sy, -np.ones_like(sx)], axis=-1).reshape(-1, 3)
    normals /= np.linalg.norm(normals, axis=1)[:, None]
    pos = np.stack([x, -y, -relief], axis=-1).reshape(-1, 3)
    shade = finish.light(pos, normals, mat.ravel(), np.where(mat.ravel() == 0, .33, 0),
                         1 / np.maximum(1, distance_transform_edt(relief > 0).ravel()))
    rgb = np.asarray(finish.palette(), 'u1').reshape(-1, 3)[finish.indices(mat.ravel(), shade)]
    rgba = np.column_stack((rgb, (relief.ravel() > 0) * np.uint8(255)))
    rgba[relief.ravel() == 0] = 0
    return rgba.reshape(*x.shape, 4)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    args = parser.parse_args()
    for code, (symbol, template) in DIES.items():
        target = ROOT / f'src/main/resources/assets/gtsr/textures/gui/{code}_boss_frame.png'
        result = badge(code, template)
        with io.BytesIO() as data:
            Image.fromarray(result).save(data, format='PNG', optimize=True)
            if args.write:
                target.write_bytes(data.getvalue())
            elif not np.array_equal(np.asarray(Image.open(target).convert('RGBA')), result):
                raise ValueError(f'Insignia out of date for {code} ({symbol})')
            print(f'{code} {symbol} {len(data.getvalue())}B')
