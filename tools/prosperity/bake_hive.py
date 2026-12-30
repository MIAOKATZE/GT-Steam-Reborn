# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
"""DC-08. ToolGT bake of hammered shells, vein membranes and brood chamber valves."""
import argparse

from rig_bake import ROOT, Finish, paint_armor, publish
import numpy as np

FINISH = {
    'shell': '37474d', 'scale': '232835', 'graphite': '2f343e', 'steel': '506970',
    'silver': '96a6a0', 'coal': '191b26', 'bronze': '976137', 'brass': 'af905e',
    'bone': 'd7bf8c', 'resin': '773d30', 'red': 'ae5432', 'nectar': 'ffb348',
    'fire': 'fff0ab', 'ice': '8ee2d2', 'veil': '7c9991', 'amber': 'ba7742',
}
METAL = Finish(FINISH, emissive=['ice', 'nectar', 'fire'], contact=-16,
               polish=['steel', 'shell', 'silver', 'bronze', 'brass', 'bone', 'resin', 'red', 'amber'])
NAMES = METAL.names


def shade(pos, normal, mat, family, ao, edge):
    delta = METAL.light(pos, normal, mat, ao, edge)
    x, y, z = pos.T
    u = np.abs(x)

    def rib(distance, width=.072):
        return 18 * np.maximum(0, 1 - np.abs(distance) / width) - 14 * np.maximum(
            0, 1 - np.abs(distance - width) / width)

    # Follow the taper of each pressed cover, then turn the chased ridge around the faceted crown.
    delta += 17 * edge * (1 - ao) + 2.2 * np.cos(16 * (y + .18 * u))
    sleeve = np.isin(family, ('mask', 'mandible', 'crown', 'elytron'))
    line = u - y * .22
    delta += np.where(sleeve, rib(line % .94 - .2) + .6 * rib(line % .94 - .37) + 4 * np.sin(8 * line), 0)
    rim = np.isin(family, ('chamber', 'gate', 'lamp'))
    delta += np.where(rim, rib(np.hypot(x, z) + .27 * y - 7.16) + 6 * (normal[:, 1] > .24), 0)
    # Ribs belong to the moving geometry. Clear spaces stay see-through down to the final palette.
    vein = family == 'veil'
    span = u + .398 * y
    flow = y - .18 * u + .31 * z
    ribs = rib((flow - .30 * span) % 1.22 - .16, .091)
    fine = 4 * np.sin(span * 14 + np.sin(flow * 2)) + 3 * np.cos(flow * 16)
    delta[vein] = (ribs + fine + edge * 22 + 6 * np.cos(span * 3.7) - 7 * ao)[vein]
    return METAL.indices(mat, delta)


def bake(write):
    obj = ROOT / 'model/assets/gtsr/liminal/dc-08/models/dc-08.obj'
    png = ROOT / 'src/main/resources/assets/gtsr/liminal/dc-08/textures/model/dc-08.png'
    lines = obj.read_text('ascii').splitlines()

    def separation(family):
        # Do not stamp a permanent image of a folded wing or a concealed fourth-phase heart on the comb.
        offsets = np.zeros((len(family), 3))
        for i, part in enumerate(('veil', 'elytron', 'corolla', 'royal'), 1):
            offsets[family == part, 2] = i * 16
        return offsets

    uv, atlas, palette, ao = paint_armor(lines, NAMES, METAL.palette(), 11, 512, 1.15, shade, displace=separation)
    opacity = {NAMES.index('veil'): range(72, 232, 10), NAMES.index('amber'): range(93, 237, 9)}
    size = publish(obj, png, lines, uv, atlas, palette, write, ao, opacity)
    print(f'DC-08 {len(uv)} triangles, {len(atlas)}x{len(atlas)}, {size} PNG bytes including corner AO')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--write', action='store_true')
    bake(parser.parse_args().write)
