# SPDX-License-Identifier: AGPL-3.0-only
"""DO-01. Cut brass, enamel and a cracked imperial seal on a single ToolGT atlas."""
import argparse

from rig_bake import ROOT, Finish, paint_armor, publish
import numpy as np

COURT = Finish({
    'ink': '171524', 'slate': '282737', 'blue': '323746', 'patina': '34595c',
    'copper': '716052', 'steel': '627578', 'silver': 'b6c5bd', 'ivory': 'dfdacc',
    'umber': '674036', 'bronze': '996643', 'gilt': 'bd8a4a', 'gold': 'e1b96b',
    'jade': '65cdbf', 'topaz': 'ffd174', 'frost': '9be3da',
}, emissive=['jade', 'topaz', 'frost'], contact=-20,
    polish=['blue', 'patina', 'silver', 'steel', 'bronze', 'gilt', 'gold', 'ivory'])


# Prevent orbiting arms casting permanent stripes across the moving face.
def separate(family):
    offset = np.zeros((len(family), 3))
    for i, part in enumerate(['reliquary', 'zenith', 'archon', 'verdict', 'ephemeris'], 1):
        offset[family == part, 2] = 48 * i
    return offset


def shade(pos, normal, mat, family, ao, edge):
    pos = pos - separate(family)
    delta = COURT.light(pos, normal, mat, ao, edge)
    # Untextured facets keep their pigment across the diagonal of the original quad.
    if not np.any(edge):
        return COURT.indices(mat, delta)
    x, y, z = pos.T
    y = y - 22.75

    def chamfer(d, width):
        v = d / width
        return 21 * np.maximum(0, 1 - abs(v + 1)) - 30 * np.maximum(0, 1 - abs(v))

    # Engraved square stamp, broken through a single corner. Its spalled lip is slightly burnished.
    centre = family == 'reliquary'
    cut = abs(x) + .48 * abs(y + .31)
    lip = chamfer(cut - 2.47, .17) + chamfer(cut - 4.08, .18)
    crack = x - np.interp(y, [-10, -5, -2, -.4, 1.6, 2.6, 3.3, 5, 10],
                          [5, 4.8, 4.8, 4.04, 4.11, 3.46, 2.47, 2.08, 1.5])
    lip += chamfer(crack, .23) * (z < -4.7) * (y > -.9)
    # Cut graduation lines across the circumference of nested armillary bands in rest space.
    sector = np.arctan2(y, x) * 32 / np.pi
    divisions = chamfer(sector % 1 - .51, .072) + .47 * chamfer(sector % 1 - .68, .042)
    rail = np.isin(family, ['meridian', 'fold', 'horizon', 'ephemeris'])
    # Twin transverse ridges reinforce the thickness of the outer arms at grazing angles.
    profile = chamfer(abs(z - 3) - 1.26, .19) + .6 * chamfer(abs(z - 3) - 1.62, .15)
    divisions += np.where((family == 'ephemeris') & (abs(normal[:, 2]) < .45), profile, 0)
    delta += np.where(centre, lip, np.where(rail, divisions, chamfer(cut % 3 - .91, .14)))
    # Narrow reflection runs along the ruling of the brass rather than through the open gaps.
    stroke = abs(x) + y * .39 - z * .13
    delta += (20 * edge + 14 * np.maximum(0, 1 - abs(stroke % 4.96 - 1.54) / .72)) * (1 - ao)
    delta += 3.5 * np.sin(7 * stroke + 1.6 * y) + 2.7 * np.cos(12 * (y - .07 * x))
    return COURT.indices(mat, delta)


def bake(write):
    obj = ROOT / 'model/assets/gtsr/liminal/do-01/models/do-01.obj'
    png = ROOT / 'src/main/resources/assets/gtsr/liminal/do-01/textures/model/do-01.png'
    lines = obj.read_text('ascii').splitlines()

    uv, atlas, palette, ao = paint_armor(lines, COURT.names, COURT.palette(), 5, 512, 2.8, shade,
                                         displace=separate)
    size = publish(obj, png, lines, uv, atlas, palette, write, ao)
    print(f'DO-01 {len(uv)} triangles, {len(atlas)}x{len(atlas)}, {size} PNG bytes including corner AO')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    bake(parser.parse_args().write)
