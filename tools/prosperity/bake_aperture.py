# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""DO-02. Porcelain archive leaves, a single mechanical iris and a second palette on the same UVs."""
import argparse

from rig_bake import ROOT, Finish, paint_armor, publish
import numpy as np

FINISH = {
    'ink': '191926', 'scale': '2b2936', 'shale': '373745', 'slate': '454657',
    'blue': '5b6073', 'tin': '8d8b9b', 'ash': 'b3b2b4', 'sand': 'd1c6b7',
    'china': 'dbd5cb', 'wine': '571b2b', 'vermilion': 'ac3044', 'scar': 'e8334c',
    'lit': 'ff5640', 'spark': 'fff1cd',
}
EXPOSED = dict(FINISH, tin='829da7', ash='a0c0c6', wine='21495b', vermilion='218bac', scar='3de6dc',
               lit='82f9ff', spark='eefffb')
METAL = Finish(FINISH, emissive=['lit', 'scar', 'spark'], contact=-22,
               polish=['slate', 'blue', 'tin', 'ash', 'china', 'sand', 'vermilion'])
NAMES = METAL.names


def shade(pos, normal, mat, family, ao, edge):
    delta = METAL.light(pos, normal, mat, ao, edge)
    x, y, z = pos.T
    y = y - 20
    radius = np.hypot(x, y)
    # Chased fissures are polylines in rest space, continuous across all materials on one plate.
    # One side catches light while the shadow remains attached to the dark broken edge.
    def cut(d, w):
        return np.maximum(0, 1 - np.abs(d) / w)

    def fissure(distance, along):
        offsets = np.interp(along, [-22, -19, -11, -10, -7, 0, 6, 9, 15, 23, 27],
                            [1.8, .7, 1.9, -.1, .8, -.7, -.2, -2.2, -1.7, 1.3, .4])
        cutline = distance - offsets
        return 27 * cut(cutline + .33, .23) - 52 * cut(cutline, .247)

    old = family == 'cognition'
    chip = fissure(x - .24 * y + 6.9, y) + fissure(y + .17 * x + 4.1, -x)
    satin = 3.7 * np.sin(1.86 * (x - .26 * y) + .33 * z) + 2.6 * np.cos(4.6 * (y + .17 * x))
    glint = (x + .32 * y + z * .21) % 9.8
    satin += 13 * cut(glint - 3.6, .78) + 8 * cut(glint - 4.8, .22)
    delta += np.where(old, chip + satin + edge * 23 - ao * 6, edge * 16)
    delta += np.where((family == 'aperture') & (radius < 7.4), -11 + .91 * x + .74 * y, 0)
    # Faceted quartz is brightest along the real top-left bevel rather than the centre of a UV island.
    delta += np.where(family == 'pupil', 25 * cut(y - x * .38 - 1.64, .61) - 10 * (y < 0), 0)
    return METAL.indices(mat, delta)


def bake(write):
    obj = ROOT / 'model/assets/gtsr/liminal/do-02/models/do-02.obj'
    png = ROOT / 'src/main/resources/assets/gtsr/liminal/do-02/textures/model/do-02.png'
    lines = obj.read_text('ascii').splitlines()
    uv, atlas, palette, ao = paint_armor(lines, NAMES, METAL.palette(), 5, 512, 2.4, shade)
    variant = {png.with_name('do-02_alt.png'): METAL.palette(EXPOSED)}
    size = publish(obj, png, lines, uv, atlas, palette, write, ao, variants=variant)
    print(f'DO-02 {len(uv)} triangles, {len(atlas)}x{len(atlas)}, {size} PNG bytes including exposure and corner AO')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    bake(parser.parse_args().write)
