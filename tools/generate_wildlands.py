# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
"""Rebuild the sparse natural scenes in the production Remaster catalog."""

import argparse
import gzip
import json
from hashlib import sha256
from pathlib import Path

SOURCE = 'tools/generate_wildlands.py'
BASE = Path('src/main/resources/assets/gtsr/remaster')
AIR = 'minecraft:air#0'
CHEST = 'gtsr:SealedChest#2'
STONE, MOSS, SLAG = 'royal_rootstone', 'ruins_mossroot_paving', 'ruins_slag_masonry'
PLATE, IRON, PIPE = 'ruins_rust_riveted_plate', 'ruins_cast_iron_pillar', 'ruins_pressure_pipe'
LOG, STUMP, ROOT = 'ProsperityZenithLog#4', 'ProsperityZenithLog', 'royal_heartwood'
LEAF, FERN = 'ProsperityJadeLeaves', 'royal_crown_fern'
RUST, SAND, SHALE = 'ruins_furnace_firebrick', 'ruins_masonry#0', 'ruins_masonry#1'
VALVE, CHAIN = 'ruins_steam_valve', 'ruins_suspended_chain'


class Clearing:
    def __init__(self, identity, biome, name, ground):
        self.identity, self.biome, self.name, self.ground = identity, biome, name, ground
        self.blocks = {}

    def put(self, x, y, z, block):
        assert 0 <= x <= 12 and 0 <= z <= 10 and y >= 0
        self.blocks[x, y, z] = 'gtsr:' + block + ('' if '#' in block else '#0')

    def outcrop(self, x, z, *layers):
        """Uneven, overlapping geological sections, rooted at the surface."""
        for y, layer in enumerate(layers):
            self.put(x, y, z, layer)

    def run(self, x, y, z, n, block):
        for i in range(n):
            self.put(x + i, y, z, block)

    def tufts(self, *points):
        for x, z in points:
            self.outcrop(x, z, MOSS, FERN)

    def finish(self):
        # A clear entry, lid and reachable front. Unspecified cells keep the actual hillside.
        for z in range(2, 6):
            self.put(6, 0, z, self.ground)
            for y in (1, 2):
                assert (6, y, z) not in self.blocks
                self.blocks[6, y, z] = AIR
        self.blocks[6, 1, 5] = CHEST
        return self


def scenes():
    # Steppe. A buried steam main peeks through an arc of oxidised roadstone.
    s = Clearing('iron_pan', 'rusted_steppe', '铁锈洼地', SLAG)
    for x, z, h in [(1, 5, 1), (2, 6, 2), (3, 7, 2), (4, 8, 3), (5, 8, 3), (5, 9, 1),
                    (6, 8, 2), (7, 8, 3), (8, 7, 3), (9, 7, 2), (10, 6, 1), (11, 4, 1)]:
        s.outcrop(x, z, SLAG, *([RUST] * (h - 1)), STONE)
    s.run(3, 1, 6, 6, PIPE + '#4')
    s.outcrop(3, 6, PLATE, PIPE, PIPE, VALVE)
    s.outcrop(9, 6, SLAG, PLATE)
    s.tufts((2, 4), (4, 5), (10, 8), (7, 3))
    yield s.finish()

    # The wire snapped. One porcelain insulator is still on the crosspiece.
    s = Clearing('windbreak_snag', 'rusted_steppe', '断线枯桩', MOSS)
    s.outcrop(3, 6, STONE, STUMP, STUMP, STUMP, STUMP, PLATE)
    s.run(2, 5, 6, 4, LOG)
    s.put(2, 6, 6, SAND)
    s.put(5, 4, 6, CHAIN)
    s.put(5, 3, 6, CHAIN)
    s.outcrop(4, 6, MOSS, 'royal_heartwood_stairs#1')
    s.outcrop(10, 7, SLAG, STUMP, STUMP)
    s.run(6, 1, 7, 4, LOG)
    s.run(8, 1, 8, 4, LOG)
    s.outcrop(8, 6, MOSS, 'royal_heartwood_slab')
    s.outcrop(1, 5, SLAG, RUST)
    s.tufts((2, 6), (4, 4), (7, 8), (11, 6), (9, 3))
    yield s.finish()

    # Gearwork forest. Twin roots have grown over an old pipe elbow.
    s = Clearing('root_arch', 'gearwork_forest', '抱管根拱', MOSS)
    for x, z, height in [(1, 6, 2), (2, 6, 3), (3, 6, 5), (3, 7, 6), (4, 7, 5),
                         (10, 7, 5), (9, 7, 4), (9, 6, 3), (10, 5, 2), (11, 5, 1)]:
        s.outcrop(x, z, STONE, *([STUMP] * height))
    s.run(4, 5, 7, 6, LOG)
    s.run(5, 6, 7, 4, LEAF)
    s.run(3, 5, 6, 3, LEAF)
    s.run(8, 5, 6, 3, LEAF)
    s.run(5, 1, 7, 4, PIPE + '#4')
    s.outcrop(4, 7, MOSS, VALVE, ROOT, ROOT, ROOT, LOG)
    s.tufts((1, 4), (4, 5), (3, 8), (8, 8), (9, 4), (10, 8))
    yield s.finish()

    s = Clearing('hollow_stump', 'gearwork_forest', '空心树墩', ROOT)
    for x, z, h in [(3, 5, 2), (4, 5, 4), (4, 6, 5), (4, 7, 6), (5, 8, 7), (6, 8, 5),
                    (7, 8, 4), (8, 7, 5), (8, 6, 3), (8, 5, 2), (9, 5, 1)]:
        s.outcrop(x, z, STONE, *([STUMP] * h))
    s.run(1, 1, 7, 3, LOG)
    s.run(9, 1, 6, 3, LOG)
    s.run(6, 1, 9, 3, LOG)
    s.run(4, 5, 8, 2, LEAF)
    s.run(7, 4, 7, 3, LEAF)
    s.outcrop(6, 7, MOSS, PLATE, 'ruins_pressure_gauge#2')
    s.tufts((2, 6), (3, 4), (4, 8), (10, 7), (10, 4), (7, 6))
    yield s.finish()

    # Brass wastes. Mushroom rocks with dark undercut seams and pale caps.
    s = Clearing('brass_hoodoos', 'brass_desert', '风蚀石伞', SAND)
    for x, z, h in [(3, 7, 6), (9, 6, 4)]:
        s.outcrop(x, z, SLAG, RUST, *([SAND] * (h - 3)), RUST, SAND)
        s.outcrop(x + 1, z, RUST, RUST, SAND)
        s.outcrop(x, z - 1, SLAG, RUST, 'ruins_firebrick_stairs#2')
        s.run(x - 1, h, z, 3, SAND)
        s.run(x, h, z + 1, 2, STONE)
        s.put(x - 1, h, z - 1, STONE)
        s.put(x, h + 1, z, 'ruins_firebrick_slab')
    s.outcrop(7, 8, SLAG, PLATE, IRON)
    s.outcrop(2, 5, RUST, 'ruins_firebrick_slab')
    s.outcrop(11, 7, SAND, 'ruins_firebrick_slab')
    yield s.finish()

    s = Clearing('wind_window', 'brass_desert', '穿风石窗', RUST)
    for x, z, h in [(1, 7, 1), (2, 7, 2), (3, 7, 4), (3, 6, 3), (4, 7, 5),
                    (8, 7, 4), (9, 7, 4), (10, 7, 3), (10, 6, 2), (11, 5, 1)]:
        s.outcrop(x, z, SLAG, *([RUST] * (h - 1)), SAND)
    s.run(5, 4, 7, 3, SAND)
    s.run(4, 5, 7, 3, STONE)
    s.put(5, 3, 7, 'ruins_firebrick_stairs#5')
    s.put(7, 3, 7, 'ruins_firebrick_stairs#4')
    s.outcrop(8, 5, SLAG, PLATE, 'ruins_pressure_gauge#2')
    s.run(3, 1, 4, 2, 'ruins_firebrick_slab')
    yield s.finish()

    # Fumarole swamp. A vent encrusted with split basalt and an abandoned valve stem.
    s = Clearing('cinder_fumarole', 'swamp', '炭泥喷口', SHALE)
    for x, z, h in [(2, 6, 2), (3, 7, 3), (4, 7, 4), (5, 8, 3), (6, 8, 2),
                    (4, 5, 1), (5, 6, 1), (7, 7, 1), (8, 6, 2), (8, 7, 3), (9, 7, 1)]:
        s.outcrop(x, z, STONE, *([SLAG] * (h - 1)), SHALE)
    s.outcrop(5, 7, SLAG, 'ruins_masonry#8', 'ruins_rust_floor_grate#1')
    s.outcrop(7, 6, SLAG, PIPE, VALVE, PIPE)
    s.outcrop(10, 4, MOSS, SLAG)
    s.tufts((2, 4), (3, 6), (4, 8), (7, 9), (10, 7), (8, 5))
    yield s.finish()

    s = Clearing('mire_knees', 'swamp', '泥沼膝根', MOSS)
    for x, z, h in [(1, 5, 1), (3, 4, 2), (3, 6, 4), (4, 6, 3), (5, 7, 1),
                    (7, 8, 2), (8, 8, 4), (9, 8, 2), (10, 6, 3), (11, 4, 1)]:
        s.outcrop(x, z, MOSS, *([STUMP] * (h - 1)), 'royal_heartwood_stairs#1')
    s.run(4, 1, 7, 4, LOG)
    s.run(8, 1, 6, 2, LOG)
    s.outcrop(8, 5, SLAG, PLATE, 'ruins_riveted_plate_slab')
    s.run(2, 3, 6, 2, LEAF)
    s.tufts((1, 6), (2, 3), (4, 4), (6, 8), (8, 7), (9, 5), (11, 6))
    yield s.finish()

    # Sanzu shoreline. Bleached driftwood tangled in the last lengths of a mooring.
    s = Clearing('driftwood_snarl', 'lake', '缆桩浮木', STONE)
    s.run(2, 1, 6, 9, LOG)
    s.run(6, 1, 7, 6, LOG)
    s.run(4, 2, 6, 4, LOG)
    s.run(2, 1, 5, 3, 'royal_heartwood_slab')
    s.outcrop(3, 6, STONE, STUMP, STUMP, PLATE)
    s.put(3, 3, 5, PLATE)
    s.put(3, 2, 5, CHAIN)
    s.outcrop(8, 6, MOSS, LOG, ROOT, 'royal_root_fence')
    s.outcrop(9, 4, SAND, STONE)
    s.tufts((2, 7), (5, 8), (7, 4), (10, 5))
    yield s.finish()

    s = Clearing('strand_stones', 'lake', '潮痕叠石', SAND)
    for x, z, h in [(1, 6, 1), (2, 6, 2), (3, 6, 3), (3, 7, 4), (4, 7, 3),
                    (7, 8, 1), (8, 8, 2), (9, 7, 4), (9, 6, 2), (10, 7, 3), (11, 7, 1)]:
        s.outcrop(x, z, MOSS, STONE, *([SAND] * (h - 1)))
    s.run(3, 4, 7, 3, STONE)
    s.run(8, 4, 7, 2, STONE)
    s.outcrop(5, 6, STONE, STUMP, 'royal_root_fence', 'royal_root_fence')
    s.outcrop(8, 5, SAND, 'ruins_riveted_plate_slab')
    s.tufts((2, 5), (4, 6), (10, 6))
    yield s.finish()

    # Withered riverbed. A stranded channel gauge and a broken spillway in layered alluvium.
    s = Clearing('silt_gauge', 'rivers', '淤埋水尺', STONE)
    for x, z, n in [(2, 7, 5), (3, 8, 3), (8, 5, 4), (7, 6, 4), (1, 4, 3)]:
        s.run(x, 0, z, n, STONE)
        s.run(x, 1, z, n - 1, 'ruins_firebrick_slab')
    s.outcrop(4, 7, STONE, SLAG, SAND, IRON, SAND, IRON, PLATE)
    s.outcrop(5, 7, STONE, RUST, STONE)
    s.outcrop(9, 6, STONE, SLAG, 'ruins_pressure_gauge#2')
    s.outcrop(8, 6, SAND, RUST)
    s.outcrop(2, 6, SLAG, 'ruins_firebrick_slab')
    yield s.finish()

    s = Clearing('stranded_sluice', 'rivers', '搁浅泄洪管', SLAG)
    for x, z, h in [(1, 5, 1), (2, 5, 2), (3, 6, 3), (4, 7, 2), (4, 8, 1),
                    (7, 7, 1), (8, 7, 2), (9, 6, 2), (10, 6, 1), (11, 6, 1)]:
        s.outcrop(x, z, STONE, *([SLAG] * (h - 1)), STONE)
    s.run(4, 1, 6, 5, PIPE + '#4')
    s.outcrop(4, 6, SLAG, PIPE, PIPE, VALVE, PIPE)
    s.outcrop(8, 6, SLAG, PLATE, 'ruins_rust_floor_grate#1')
    s.run(8, 1, 4, 3, LOG)
    s.run(2, 1, 7, 2, 'ruins_firebrick_slab')
    yield s.finish()


def encoded(data):
    return json.dumps(data, ensure_ascii=False, separators=(',', ':')).encode()


def asset(base, name, data):
    raw = encoded(data)
    path = base / name
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('wb') as target:
        with gzip.GzipFile(filename='', mode='wb', fileobj=target, mtime=0) as archive:
            archive.write(raw)
    return dict(file=name, sha256=sha256(raw).hexdigest())


def export(base, scene):
    identity = scene.identity
    palette = sorted(set(scene.blocks.values()))
    runs = []
    for (x, y, z), material in sorted(scene.blocks.items(), key=lambda p: (p[0][1], p[0][2], p[0][0])):
        key = palette.index(material)
        if runs and runs[-1][1:3] == [y, z] and runs[-1][4] == key and runs[-1][0] + runs[-1][3] == x:
            runs[-1][3] += 1
        else:
            runs.append([x, y, z, 1, key])
    prefix = 'prefabs/' + identity + '-v0'
    section = dict(x=0, z=0, **asset(base, prefix + '/0_0.json.gz', runs))
    lo, hi = ([op(axis) for axis in zip(*scene.blocks)] for op in (min, max))
    extent = [b - a + 1 for a, b in zip(lo, hi)]
    nominal = [13, extent[1], 11]
    placement = dict(category='nature', biome=scene.biome, entrance=[6, 0, 2], layout='natural-prefab')
    chest = dict(id=identity + '-cache', x=6, y=1, z=5, role='chest', approach=[6, 1, 4],
                 facing='north', material=CHEST, unlockMode='direct', tierMin=1, tierMax=2, runtimeEnabled=True)
    metadata = dict(id=identity, name=scene.name, category='nature', size=nominal, futurePlacement=placement,
                    surfaceEntrance=dict(x=6, z=2, topY=0), lootPlan7=[chest], spawns=[], spawnerPlan=[])
    air = sum(v == AIR for v in scene.blocks.values())
    source = sha256(encoded([palette, runs, metadata])).hexdigest()
    header = dict(id=identity, variant=0, min=lo, max=hi, extent=extent, nominal=nominal, yMin=lo[1],
                  yMax=hi[1], solidCount=len(scene.blocks) - air, airCount=air, sourceSha256=source)
    manifest = dict(schemaVersion=7, **header, palette=palette, metadata=metadata, slices=[section])
    return dict(**header, **asset(base, prefix + '.json.gz', manifest), placement=dict(futurePlacement=placement))


def generate(base):
    catalog = base / 'catalog.json'
    data = json.loads(catalog.read_bytes())
    for s in scenes():
        for group, row in [('structures', dict(id=s.identity, category='nature', source=SOURCE)),
                           ('prefabs', export(base, s))]:
            table = data[group]
            for i, old in enumerate(table):
                if old['id'] == s.identity:
                    table[i] = row
                    break
            else:
                table.append(row)
    catalog.write_bytes(encoded(data))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=BASE)
    generate(parser.parse_args().base)
