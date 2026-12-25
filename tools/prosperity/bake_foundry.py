# SPDX-License-Identifier: AGPL-3.0-only
"""Rebuild DC-02's pressed and heat-tempered steel. Follow --write with MiaoModel updateModelPack."""
import argparse
import json
from pathlib import Path

from rig_bake import ROOT, paint_armor, publish
import numpy as np
from pixel_layers import apply_layers, validate_recipe

FINISH = {
    'blue': '4d5e68', 'scale': '232731', 'iron': '87949c', 'copper': 'aa6937',
    'oxide': '753e2e', 'soot': '2e3541', 'brass': 'bd8d4b', 'clay': '77523d',
    'steel': '636e78', 'chrome': 'b6b6a9', 'stripe': 'cd9138', 'lamp': 'ffae4c',
    'coal': '161822', 'heat': 'bf5428', 'fire': 'ffda80', 'slag': '513e36',
}
NAMES = list(FINISH)
PALETTE = np.asarray([list(bytes.fromhex(v)) for v in FINISH.values()], int)


def shade(pos, normal, mat, family, ao, edge):
    # Reuse the same light directions and clear-coat masks as the throne. Different steel, less bright.
    recipe = json.loads(Path(__file__).with_name('throne-layers.json').read_bytes())
    recipe['protect'] = ['lamp', 'fire', 'heat']
    for layer in recipe['layers']:
        if layer['mask'] == 'specular':
            layer['materials'] = ['steel', 'iron', 'chrome', 'brass', 'copper', 'blue']
        if layer['mask'] == 'contact':
            layer['delta'] = -17
    validate_recipe(recipe)
    rgba = np.full((1, len(mat), 4), 255, 'u1')
    rgba[0, :, :3] = PALETTE[mat]
    result, _, _ = apply_layers(recipe, rgba, pos[None], normal[None], mat[None], NAMES,
                                ao=ao[None], edge=edge[None], with_baseline=True)
    delta = (result[0, :, :3].astype('i2') - rgba[0, :, :3]).mean(1)
    x, y, z = pos.T
    u = np.abs(x)
    front = normal[:, 2] < -.65
    base = (1 - ao) * edge

    def ridge(distance, width=.072):
        return 19 * np.maximum(0, 1 - abs(distance) / width) - 16 * np.maximum(0, 1 - abs(distance - width) / width)

    # Rolled hard edges catch light. Mill marks have a direction; no independent per-pixel noise.
    delta += 12 * base + 2.9 * np.sin((y + .032 * z) * 16) + 1.8 * np.sin(x * 36 - z * .42)
    # Black fireclay on the inside, copper-coloured heat bloom near the gap between the cast doors.
    door = family == 'door'
    delta += np.where(door & ~front, -19 * np.maximum(0, 1 - u * .66), 0)
    delta += np.where(door & front, ridge(abs(y - 9.03) + .38 * u - .96) - 10 * (u < .18), 0)
    # A step pressed into each cheek plate. The return edge stays visible around a chamfer.
    shell = (family == 'shoulder') & front
    line = abs(y - 11.50) + .43 * np.maximum(0, abs(u - 4.30) - .75)
    delta += np.where(shell, ridge(line - 1.06) + ridge(line - 1.30) - 10 * (line > 1.36), 0)
    limb = np.isin(family, ['arm', 'forearm', 'leg', 'shin', 'foot'])
    delta += np.where(limb, ridge((y + .24 * z) % 1.74 - .19, .052) - 7 * (y < 1), 0)
    # Each hammer has a wider worn edge on the side facing in toward the casting bed.
    hammer = np.isin(family, ['breaker', 'hand', 'ram'])
    wear = np.clip((1.67 + .16 * x - y + .10 * np.sin(x * 12 + z * 5)) * 2, 0, 1)
    delta += np.where(hammer, (24 + 12 * base) * wear + ridge(u + .4 * y - 5.1), 0)
    delta += np.where(mat == NAMES.index('coal'), -6, 0)
    delta[np.isin(mat, [NAMES.index(n) for n in recipe['protect']])] = 0
    return mat * 16 + 7 + np.clip(np.rint(delta / 6), -7, 8).astype(int)


def bake(write):
    obj = ROOT / 'model/assets/gtsr/liminal/dc-02/models/dc-02.obj'
    png = ROOT / 'src/main/resources/assets/gtsr/liminal/dc-02/textures/model/dc-02.png'
    lines = obj.read_text('ascii').splitlines()
    colors = np.clip(PALETTE[:, None] + 6 * np.arange(-7, 9)[None, :, None], 0, 255).astype('u1').ravel().tolist()

    def separation(family):
        shifts = np.zeros((len(family), 3))
        for i, part in enumerate(('door', 'ram', 'breaker', 'mantlet'), 1):
            shifts[family == part, 2] = i * 12
        return shifts

    uv, atlas, palette, ao = paint_armor(lines, NAMES, colors, 12, 512, 1.15, shade, displace=separation)
    size = publish(obj, png, lines, uv, atlas, palette, write, ao)
    print(f'DC-02 {len(uv)} triangles, {len(atlas)}x{len(atlas)}, {size} PNG bytes including corner AO')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    bake(parser.parse_args().write)
