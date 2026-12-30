# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""Offline, reproducible ToolGT material bake for DC-10.

python -B -X utf8 tools/prosperity/bake_throne.py [--write]
ToolGT-材质烘焙, NumPy, SciPy and Pillow are authoring dependencies only.
The OBJ is the source. A '# bake brass' comment binds a run of faces to a
finish. Append 'mean' to share a single padded shade on a small or occluded
surface. The baked PNG, existing UVs and camera never drive the calculation.
"""
import argparse
import json
from pathlib import Path

from rig_bake import ROOT, baked_uv, pack, publish, read_mesh
import numpy as np
from geometry_bake import _ambient, _charts, _raster
from pixel_layers import apply_layers, validate_recipe

OBJ = ROOT / 'model/assets/gtsr/liminal/dc-10/models/dc-10.obj'
PNG = ROOT / 'src/main/resources/assets/gtsr/liminal/dc-10/textures/model/dc-10.png'
DENSITY, SIZE = 16, 512
FINISH = {
    'plum': '4a4159', 'ink': '27212f', 'brass': 'b2884a', 'bone': 'd5bd93',
    'seal': 'e2b1d4', 'ruby': '86384b', 'steel': '918198', 'oxblood': '624957',
    'ochre': '9e8a70', 'violet': '3e344a', 'patina': '6d617d', 'cloth': '392937',
}
NAMES = list(FINISH)
PALETTE = np.array([list(bytes.fromhex(rgb)) for rgb in FINISH.values()], dtype=int)


def project(p, materials, parts):
    normals = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0])
    normals /= np.linalg.norm(normals, axis=1)[:, None]
    model = dict(p=p, n=np.repeat(normals[:, None], 3, axis=1), mat=materials,
                 old_uv=np.zeros((*p.shape[:2], 2)), colors=np.ones((*p.shape[:2], 4)),
                 descs=[{} for _ in NAMES], imgs=[None] * len(NAMES))
    charts, uv, w, h, normals, edges = _charts(model, DENSITY, facet_angle=8)
    data, faces = _raster(model, charts, uv, w, h, normals, edges, DENSITY)
    # The two rings are visible only during sound_vacuum. Keep their own samples, but do not
    # imprint their resting silhouette on the permanent seat and the hem of the robe.
    model['mat'] = np.where(parts == 'vacuum', len(NAMES), materials)
    model['descs'].append({'alphaMode': 'BLEND', 'pbrMetallicRoughness': {'baseColorFactor': [1, 1, 1, 0]}})
    model['imgs'].append(None)
    data['ao'] = _ambient(model, data, faces, normals, DENSITY)
    return charts, uv, data


def engraving(positions, normals, family, m, ao, edge, delta):
    """Mirror the chasing about the breastbone. Marks follow the metal across triangle boundaries."""
    x, y, z = positions.T
    front = normals[:, 2] < -.54
    u = np.abs(x)
    clear = np.clip(1.05 - ao, 0, 1)

    def band(distance, width):
        return np.maximum(1. - np.abs(distance) / width, 0.)

    def ridge(distance):
        return 17 * band(distance, .078) - 13 * band(distance - .072, .067)

    def material(*names):
        return np.isin(m, [NAMES.index(name) for name in names])

    metal = material('plum', 'brass', 'bone', 'steel', 'ochre', 'violet', 'patina')
    delta += np.where(metal, (12 * edge + 4) * clear - 2 * ao, 0)
    delta += np.where(material('brass', 'bone', 'ochre'), 6 + 11 * clear, 0)
    delta += np.where(material('ruby'), 5 + 7 * clear, 0)
    # Break the reflection on the bevel. Avoid outlines on the silhouette.
    angle = (y + .37 * x - .32 * z) * .98 + normals[:, 0] * .48 + normals[:, 1] * .71
    foil = band((angle + 1.48) % 3.52 - 1.76, .33)
    delta += np.where(metal & front, (15 * foil - 5 * band((angle + 1.07) % 3.52 - 1.76, .155)) * clear, 0)
    cuff = np.isin(family, ['sleeve', 'shoulder', 'palm', 'thorax']) & front
    seam = (y + .22 * u - .13) % .557
    delta += np.where(cuff & ~material('ruby'), ridge(seam - .135) * (.46 + .5 * clear), 0)
    delta += np.where((family == 'palm') & front & material('ochre'), 16 * clear * band(y - 3.87, .28), 0)

    # Shield fluting follows the raised lozenges on the two outer piers.
    side = (family == 'throne') & front & (z < -1.8)
    radius = u - (3.71 + .036 * (y - 4.96))
    k = np.abs(radius) + np.abs(y - 4.93) * .22
    detail = 7 * np.sign(radius) + ridge(k - .64) + .9 * ridge(k - .83) + ridge(k - .25)
    detail += 7 * band(np.abs(radius) - .57, .14) * np.cos((y - 5) * 4)
    delta += np.where(side & material('plum', 'ink', 'violet'), detail, 0)
    wear = 18 * band(y - 6.38 + 2 * radius, .39) + 12 * band(y - 3.05 + 2 * radius, .29)
    delta += np.where(side & material('brass'), wear, 0)

    bezel = (family == 'astrolabe') & front
    ring = np.hypot(x, y - 6.56)
    delta += np.where(bezel & ~material('ruby'), ridge(ring - .8) + ridge(ring - .57), 0)
    facets = 20 * band(x + .21 + (y - 6.56) * .7, .084) + 8 * band(y - 6.78, .17)
    delta += np.where(bezel & material('ruby'), facets, 0)
    gold = 18 * band(y - .26 * u - 10.58, .41) + 6 * clear
    delta += np.where((family == 'crown') & front & ~material('ink'), gold, 0)
    visor = 10 * band(y + .32 * u - 9.49, .19) + ridge(y + .24 * u - 8.82) * .74
    delta += np.where((family == 'head') & front & metal, visor, 0)

    # The two hanging panels share one embroidered chevron.
    textile = (family == 'robe') & front & (z < -2.9) & material('ruby')
    seam = u - .08 * (y - 2.6)
    pleat = 7 * np.sin(14 * seam) - 3 * np.sin(28 * seam)
    delta += np.where(textile, pleat + ridge(seam - .45) + ridge(y - .52 * u - 1.81) + 7 * band(u, .085), 0)
    base = (family == 'dais') & (abs(normals[:, 1]) < .3)
    delta += np.where(base, ridge(y - .23) + .45 * ridge(y - .56), 0)
    delta[material('seal')] = 0
    return delta


def shade(data, families):
    mask = data['coverage']
    mat = data['material_id'][mask]
    pos, normal, ao, edge = [data[key][mask] for key in ('position', 'normal', 'ao', 'edge')]
    recipe = json.loads(Path(__file__).with_name('throne-layers.json').read_bytes())
    validate_recipe(recipe)
    rgba = np.full((1, len(mat), 4), 255, dtype='u1')
    rgba[0, :, :3] = PALETTE[mat]
    result, _, _ = apply_layers(recipe, rgba, pos[None], normal[None], mat[None], NAMES,
                                ao=ao[None], edge=edge[None], with_baseline=True)
    delta = (result[0, :, :3].astype('i2') - rgba[0, :, :3]).mean(1)
    steps = engraving(pos, normal, families[data['island'][mask]], mat, ao, edge, delta)
    grid = np.full(mask.shape, -1, dtype='i2')
    grid[mask] = mat * 16 + 7 + np.clip(np.rint(steps / 7), -7, 8).astype(int)
    return grid


def palette():
    w = np.arange(-7, 9)
    swatches = PALETTE[:, None, :] + 7 * w[None, :, None]
    lo, hi = np.minimum(w, 0), np.maximum(w, 0)
    for name in ('brass', 'bone', 'ochre'):
        i = NAMES.index(name)
        swatches[i] = PALETTE[i] + np.stack([lo * 7 + hi * 9, w * 8, lo * 4 + hi * 10], axis=1)
    return np.clip(swatches, 0, 255).astype('u1').ravel().tolist()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true', help='Update OBJ bindings and the indexed skin')
    args = parser.parse_args()
    lines = OBJ.read_text('ascii').splitlines()
    p, materials, parts, flat = read_mesh(lines, NAMES)
    charts, local, data = project(p, materials, parts)
    ids = np.empty(len(p), int)
    for i, chart in enumerate(charts):
        ids[chart['ids']] = i
    first = np.array([chart['ids'][0] for chart in charts])
    for labels in (materials, parts, flat):
        if not np.array_equal(labels[first[ids]], labels):
            raise ValueError('A surface crosses a finish, part or averaging boundary')
    grid = shade(data, parts[first])
    atlas, offsets = pack(grid, charts, flat[first], SIZE)
    pixels = baked_uv(charts, local, ids, offsets, flat)
    for sample in (*pixels.transpose(1, 0, 2), pixels.mean(1)):
        x, y = np.floor(sample).astype(int).T
        if not np.array_equal(atlas[y, x] // 16, materials):
            raise ValueError('UV escapes its material')
    size = publish(OBJ, PNG, lines, pixels, atlas, palette(), args.write)
    print(f'DC-10 {len(p)} triangles, {len(charts)} charts, {SIZE}x{SIZE}, {size} PNG bytes')


if __name__ == '__main__':
    main()
