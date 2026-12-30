# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Rebind the field rigs to their MiaoModel meshes. Finish runs belong to the OBJ, never the previous PNG."""
import argparse

from rig_bake import ROOT, Finish, paint_roster, publish
import numpy as np

# Finishes reused across a family are overridden only where the unit needs a different far silhouette.
PAINT = {
    'ash': '191d29', 'shade': '383142', 'plate': '435667', 'scale': '708d92', 'fold': '773a46',
    'bone': 'd0bb92', 'coat': '884337', 'stone': '70abb3', 'oxide': '45716a',
    'gilt': 'b4874e', 'silver': 'bfccd1', 'lamp': '8df5dd',
}
# Each recipe specifies texels per block, the direction of the tooling and pigment substitutions.
RECIPES = {
    'dr-01': (18, 'plate', dict(plate='3f485e', scale='777d93', fold='883a50', stone='9378ad', lamp='cf9dfa')),
    'dr-03': (18, 'plate', dict(plate='7c959a', shade='3f4b58', coat='98523a', lamp='ffbf66')),
    'dr-04': (22, 'shell', dict(bone='c49672', ash='321e2b', fold='803c44', gilt='895236', lamp='ff9270')),
    'dr-09': (18, 'plate', dict(plate='415767', bone='c3b393', scale='83979c', fold='873440', lamp='81e3d9')),
    'dr-11': (18, 'cloth', dict(scale='81866b', shade='424e40', fold='723929', gilt='a2653b', lamp='c6e593')),
    'dr-12': (18, 'shell', dict(plate='494251', bone='c9af8d', scale='847e76', stone='e2753d', lamp='ff8b4e')),
    'dr-14': (20, 'fin', dict(coat='64a2ad', shade='3c5474', fold='70618c', bone='bcd4bf', lamp='9bfaf6')),
    'dr-15': (24, 'fin', dict(plate='304d5e', bone='c1c1a2', lamp='ff81a9')),
    'dr-17': (18, 'root', dict(shade='523940', coat='9b5b37', scale='627d60', lamp='ffa25f')),
    'dr-18': (24, 'plate', dict(plate='435251', bone='c6b08c', gilt='be7f38', lamp='ffdc79')),
    'dr-20': (22, 'bell', dict(plate='73718a', shade='423950', lamp='bc9eff')),
    'di-01': (14, 'bell', dict(plate='536785', ash='1b1427', fold='5f506e', scale='9779c0', lamp='e4adfd')),
    'di-02': (10, 'plate', dict(coat='793749', plate='493950', stone='5faea4', oxide='476e7c', lamp='8cffdb')),
    'di-04': (14, 'shell', dict(plate='355261', scale='81a59d', coat='377469', stone='67baaa', lamp='82fddd')),
    'di-05': (14, 'shell', dict(plate='717459', shade='434536', fold='82314b', stone='c88496', lamp='ffb2c2')),
    'di-07': (8, 'root', dict(plate='665839', scale='789071', shade='263229', oxide='356759', lamp='a3fbc6')),
    'di-08': (16, 'cloth', dict(plate='474462', bone='d6bda7', fold='773856', stone='d6558a', lamp='ff84ab')),
    'di-10': (15, 'plate', dict(plate='3c5674', scale='7298aa', silver='becdd3', gilt='b08342', lamp='9feaff')),
    'di-11': (16, 'root', dict(shade='2b4d43', scale='79a367', fold='78263e', lamp='affeab')),
    'di-12': (14, 'fin', dict(shade='304059', coat='635780', scale='477b83', lamp='9bf6ff')),
    'di-13': (14, 'bell', dict(oxide='477871', shade='453149', gilt='aa6240', lamp='a4ffda')),
}


def tooling(code, cut, pigment, density):
    """Relief follows the stance of the piece. Keep marks at least one texel wide and off the lamps."""
    width = 1.16 / density

    def rib(axis):
        return 19 * np.maximum(0, 1 - np.abs(axis) / width) - 16 * np.maximum(
            0, 1 - np.abs(axis - width) / width)

    def shade(pos, normal, mat, group, ao, edge):
        x, y, z = pos.T
        u = np.abs(x)
        delta = pigment.light(pos, normal, mat, ao, edge)
        delta += 15 * edge * (1 - ao) + 4 * normal[:, 1] - 8 * np.maximum(0, 1 - y / .38)
        if cut == 'plate':
            # Broad diagonal glints break at a seam. Bands stay square to the engraved front.
            s = .5 * x + .67 * y - .21 * z
            detail = 6 * np.cos(10 * s) + 12 * np.maximum(0, np.cos(7 * s)) ** 7
            if code in ('dr-09', 'di-10'):
                soldier = code == 'dr-09'
                center = .60 if soldier else .627
                h = y - (1.12 if soldier else 2.47)
                axis = np.abs(x - center) + (.40 if soldier else .46) * np.abs(h)
                border = .29 if soldier else .55
                shield = (np.char.find(group, 'shield') >= 0) & (normal[:, 2] < -.45)
                detail += shield * (rib(axis - border) + .9 * rib(axis - border * .48) + 7 * (axis < border))
            elif code == 'di-02':
                detail += rib((y + .14) % .8873 - .26)
            elif code == 'dr-03':
                detail += rib(((y + .28 * x) % .68) - .17) * (group == 'basket')
            else:
                detail += rib((y - .48 * u) % .69 - .23) * .6
        elif cut == 'shell':
            v = y + .18 * z - .28 * u
            detail = .85 * rib(v % .59 - .16) + 5 * np.sin(9 * (u + .43 * z))
        elif cut == 'cloth':
            t = (x + .14 * np.sin(y * 3.4) + z * .36) * 16
            detail = 7 * np.cos(t) + 4 * np.sin(t * 1.9) + .8 * rib((y + .6 * u) % .72 - .19)
        elif cut == 'fin':
            t = y - .43 * u + .12 * z
            detail = rib((t + .06 * np.cos(4 * z)) % .49 - .135) * .76 + 6 * np.cos(8 * t + 3 * u)
        elif cut == 'root':
            t = z + .17 * u + .13 * y
            detail = 6 * np.sin(14 * t) + .78 * rib((t + .08 * np.cos(y * 4)) % .67 - .20)
        else:
            # Lathe cuts, with one polished quarter following the bell's curvature.
            r = np.hypot(x, z)
            detail = rib((y + r * .22) % .52 - .15) + 8 * np.cos(7 * (x + z * .41))
        delta += detail * (1 - ao * .57)
        return pigment.indices(mat, delta)
    return shade


def bake(code, write):
    density, cut, colors = RECIPES[code]
    pigment = Finish({**PAINT, **colors}, emissive=['lamp'], polish=['gilt', 'silver', 'plate', 'scale', 'coat',
                     'bone', 'stone'], contact=-18)
    obj = ROOT / f'model/assets/gtsr/liminal/{code}/models/{code}.obj'
    png = ROOT / f'src/main/resources/assets/gtsr/liminal/{code}/textures/model/{code}.png'
    lines = obj.read_text('ascii').splitlines()
    material, slot = [], None
    for line in lines:
        if line.startswith('g '):
            slot = None
        elif line.startswith('# finish '):
            slot = pigment.names.index(line.split()[2])
        elif line.startswith('f '):
            if slot is None:
                raise ValueError(f'{code} has a face without a finish')
            material.append(slot)

    def classify(center, normal, group, area):
        mat = np.asarray(material)
        # The charge contour has one swatch and follows animated intensity, never an atlas offset.
        threshold = np.where(normal[:, 1] < -.82, 10, 4)
        return mat, np.isin(mat, pigment.lit) | (area * density ** 2 < threshold)

    def separate(group):
        # The fleeting strike, separate from the figure, cannot leave a shadow at rest.
        movement = np.zeros((len(group), 3))
        for word in ('dust', 'flash', 'warning', 'projectile', 'wave', 'swarm', 'smoke', 'web_strand'):
            movement[np.char.find(group, word) >= 0, 0] = 16
        return movement

    stats = {}
    uv, atlas, palette, ao = paint_roster(lines, pigment, density, 256, classify, tooling(code, cut, pigment, density),
                                         displace=separate, stats=stats)
    size = publish(obj, png, lines, uv, atlas, palette, write, ao)
    print(f'{code} {len(uv)} triangles, {len(atlas)}x{len(atlas)}, {stats["tiles"]} tiles, '
          f'{stats["occupancy"]:.0%} padded, {size} PNG bytes including corner AO', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    parser.add_argument('codes', nargs='*')
    args = parser.parse_args()
    for name in args.codes or RECIPES:
        bake(name, args.write)
