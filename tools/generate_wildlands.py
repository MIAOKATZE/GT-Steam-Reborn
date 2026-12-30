# SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
# See LICENSE in the project root for all seven terms.
"""Rebuild the sparse natural scenes in the production Remaster catalog."""

import argparse
import gzip
import json
from hashlib import sha256
from pathlib import Path

SOURCE = 'tools/generate_wildlands.py'
BASE = Path('src/main/resources/assets/gtsr/remaster')
AIR = 'minecraft:air#0'
CHEST = 'gtsr:SealedChest#'
SIDES = {(0, -1): ('north', 2), (0, 1): ('south', 3), (-1, 0): ('west', 4), (1, 0): ('east', 5)}
STONE, MOSS, SLAG = 'royal_rootstone', 'ruins_mossroot_paving', 'ruins_slag_masonry'
PLATE, IRON, PIPE = 'ruins_rust_riveted_plate', 'ruins_cast_iron_pillar', 'ruins_pressure_pipe'
LOG, STUMP, ROOT = 'ProsperityZenithLog#4', 'ProsperityZenithLog', 'royal_heartwood'
LEAF, FERN = 'ProsperityJadeLeaves', 'royal_crown_fern'
RUST, SAND, SHALE = 'ruins_furnace_firebrick', 'ruins_masonry#0', 'ruins_masonry#1'
VALVE, CHAIN = 'ruins_steam_valve', 'ruins_suspended_chain'
CHIP, SPLIT, GRATE = 'ruins_firebrick_slab', 'royal_heartwood_slab', 'ruins_rust_floor_grate#1'
BARK, BOLE, FENCE = 'royal_zenith_log_stairs', 'ProsperityZenithLog#8', 'royal_root_fence'
SILT, SOOT = 'ruins_rootbound_brick', 'ruins_sootstone_tiles'


class Clearing:
    def __init__(self, identity, biome, name, ground):
        self.identity, self.biome, self.name, self.ground = identity, biome, name, ground
        self.blocks = {}

    def put(self, x, y, z, block):
        assert 0 <= x <= 12 and 0 <= z <= 10 and y >= 0
        self.blocks[x, y, z] = 'gtsr:' + block + ('' if '#' in block else '#0')

    def outcrop(self, x, z, *layers):
        for y, layer in enumerate(layers):
            self.put(x, y, z, layer)

    def patch(self, y, block, *points):
        for x, z in points:
            self.put(x, y, z, block)

    def run(self, x, y, z, n, block):
        for i in range(n):
            self.put(x + i, y, z, block)

    def tufts(self, *points):
        for x, z in points:
            self.outcrop(x, z, MOSS, FERN)

    def finish(self, cache, *turns, widen=()):
        """Follow a level, reversible walk from the apron to the working side of the cache."""
        self.entry, self.cache, self.approach = turns[0], cache, turns[-1]
        x, z = cache
        self.facing, meta = SIDES[self.approach[0] - x, self.approach[1] - z]
        walk = {cache, *widen}
        for (a, b), (c, d) in zip(turns, turns[1:]):
            assert (a == c) != (b == d)
            walk.update((i, j) for i in range(min(a, c), max(a, c) + 1) for j in range(min(b, d), max(b, d) + 1))
        for i, j in walk:
            if (i, 0, j) not in self.blocks:
                self.put(i, 0, j, self.ground)
            for y in (1, 2):
                assert (i, y, j) not in self.blocks, (self.identity, i, y, j)
        self.blocks[x, 1, z] = CHEST + str(meta)
        # A dry natural site may still stand two blocks above the entrance datum. Keep the
        # authored silt, roots and fern tips visible, leaving every intervening column untouched.
        for i, y, j in tuple(self.blocks):
            if y == 0:
                self.blocks.setdefault((i, 1, j), AIR)
                self.blocks.setdefault((i, 2, j), AIR)
        return self


def scenes():
    # Failed pressure main. Three broken oxidation fronts deepen towards the bare sump.
    s = Clearing('iron_pan', 'rusted_steppe', '铁锈洼地', STONE)
    for x, z, h in [(1, 6, 1), (2, 7, 1), (3, 8, 2), (4, 8, 2), (5, 9, 1), (7, 9, 1),
                    (9, 8, 2), (10, 7, 2), (10, 6, 1), (11, 4, 1), (10, 3, 1), (8, 2, 2),
                    (7, 2, 1), (5, 1, 1), (4, 2, 2), (3, 2, 1), (2, 3, 1)]:
        s.outcrop(x, z, STONE, *([RUST] * (h - 1)), CHIP if h == 1 or x in (3, 8, 10) else RUST)
    s.patch(0, RUST, (2, 5), (3, 6), (4, 7), (5, 7), (6, 8), (8, 8), (9, 6),
            (9, 5), (10, 4), (9, 3), (8, 3), (6, 2), (5, 3), (4, 3), (3, 4))
    s.patch(0, SLAG, (3, 5), (4, 5), (6, 7), (8, 6), (8, 4), (7, 3), (6, 3), (5, 4))
    s.run(6, 0, 5, 2, SOOT)
    s.put(8, 0, 5, PIPE)
    s.run(6, 0, 4, 2, SOOT)
    s.outcrop(5, 5, SOOT, SLAG, PLATE)
    s.outcrop(5, 6, SLAG, SLAG, RUST)
    s.outcrop(6, 6, SLAG, CHIP)
    s.outcrop(9, 4, RUST, CHIP)
    s.run(6, 1, 5, 3, PIPE + '#4')
    s.put(7, 2, 5, VALVE)
    s.put(7, 0, 6, PLATE)
    s.outcrop(9, 7, RUST, RUST, CHIP)
    s.tufts((1, 3), (2, 8), (5, 2), (8, 9), (10, 8), (11, 3))
    yield s.finish((8, 7), (1, 4), (4, 4), (4, 7), (7, 7), widen=[(1, 5), (3, 5), (3, 6), (7, 6)])

    # Broken telegraph pole. The insulator survives on one horn. Follow the loose lead into the grass.
    s = Clearing('windbreak_snag', 'rusted_steppe', '断线枯桩', MOSS)
    s.outcrop(5, 5, STONE, IRON, STUMP, STUMP, STUMP, STUMP, STUMP, BARK + '#1')
    s.outcrop(5, 6, SLAG, STUMP, STUMP, ROOT, BARK + '#3')
    s.run(2, 5, 5, 3, LOG)
    s.put(4, 4, 5, BARK + '#0')
    s.put(4, 6, 5, SAND)
    s.put(2, 6, 5, PLATE)
    s.put(3, 6, 5, SPLIT)
    for y in range(1, 5):
        s.put(2, y, 5, CHAIN)
    s.outcrop(2, 5, MOSS)
    s.outcrop(7, 6, MOSS, STUMP, ROOT, BARK + '#3')
    s.run(8, 1, 6, 3, LOG)
    s.run(9, 1, 5, 3, LOG)
    s.outcrop(10, 4, STONE, IRON, STUMP, BARK + '#2')
    s.outcrop(4, 3, MOSS, PLATE, ROOT)
    s.outcrop(4, 6, SLAG, SPLIT)
    s.patch(0, STONE, (6, 6), (6, 5), (8, 8))
    s.tufts((1, 5), (2, 4), (2, 6), (3, 5), (3, 7), (4, 8), (5, 2),
            (6, 2), (7, 4), (8, 5), (10, 7), (11, 3))
    yield s.finish((5, 3), (9, 9), (9, 7), (6, 7), (6, 4), (5, 4), widen=[(8, 9), (8, 8), (6, 3)])

    # The pressure line crosses overhead at y=3. Two thick roots grip it from opposite banks.
    s = Clearing('root_arch', 'gearwork_forest', '抱管根拱', MOSS)
    for x, z, h in [(1, 5, 1), (2, 5, 2), (2, 4, 3), (3, 4, 5), (3, 3, 4), (4, 3, 3),
                    (7, 4, 5), (7, 3, 4), (8, 4, 4), (9, 4, 3), (9, 5, 2), (10, 5, 1)]:
        s.outcrop(x, z, STONE, *([STUMP] * h))
    s.run(3, 5, 4, 5, LOG)
    s.run(4, 4, 4, 3, LOG)
    s.outcrop(3, 5, PIPE, PIPE, VALVE, PIPE)
    s.put(3, 3, 4, PIPE)
    s.run(4, 3, 4, 4, PIPE + '#4')
    s.outcrop(7, 5, PIPE, PIPE, PIPE, PIPE)
    s.run(3, 6, 4, 4, LEAF)
    s.patch(5, LEAF, (2, 4), (3, 3), (4, 3), (7, 3), (8, 4), (7, 5), (8, 5))
    s.patch(4, LEAF, (2, 3), (3, 2), (8, 3), (9, 4))
    s.outcrop(3, 6, MOSS, BOLE, BARK + '#3')
    s.outcrop(3, 7, MOSS, BOLE)
    s.outcrop(9, 6, MOSS, STUMP, LEAF)
    s.run(8, 1, 7, 3, LOG)
    s.patch(0, ROOT, (5, 3), (5, 4), (6, 4), (8, 5))
    s.tufts((1, 3), (2, 6), (3, 2), (4, 6), (5, 8), (6, 7), (8, 2), (10, 4), (11, 6))
    yield s.finish((8, 5), (5, 1), (5, 6), (8, 6), widen=[(6, 1), (6, 3), (6, 4), (6, 5), (5, 7)])

    # A side split reveals the old pressure dial first. Turn behind the inner wall to reach its service box.
    s = Clearing('hollow_stump', 'gearwork_forest', '空心树墩', ROOT)
    for x, z, h in [(3, 3, 5), (3, 4, 6), (3, 5, 7), (3, 6, 5), (4, 7, 5), (5, 7, 4),
                    (6, 7, 3), (7, 7, 5), (8, 6, 4), (8, 4, 3), (7, 3, 5),
                    (7, 2, 4), (6, 2, 5), (5, 2, 6), (4, 2, 4)]:
        s.outcrop(x, z, STONE, *([STUMP] * (h - 1)), BARK + '#' + str((x + z) % 4))
    s.run(1, 1, 5, 2, LOG)
    s.run(9, 1, 6, 3, LOG)
    s.outcrop(4, 8, MOSS, BOLE, BARK + '#3')
    s.put(4, 1, 9, BOLE)
    s.outcrop(7, 8, STONE, BOLE)
    s.outcrop(9, 4, MOSS, BARK + '#1')
    s.patch(6, LEAF, (3, 6), (4, 6), (4, 7))
    s.patch(5, LEAF, (7, 8), (7, 6), (6, 7))
    s.outcrop(3, 7, STONE, ROOT, STUMP, BARK + '#3')
    s.outcrop(4, 5, SLAG, PLATE, 'ruins_pressure_gauge#5')
    s.outcrop(4, 4, MOSS, ROOT, ROOT, LOG)
    s.patch(0, MOSS, (9, 5), (10, 5), (6, 4), (7, 5))
    s.tufts((1, 4), (2, 6), (2, 7), (4, 1), (6, 6), (7, 4), (8, 2), (9, 7), (10, 3))
    yield s.finish((4, 3), (11, 5), (6, 5), (6, 3), (5, 3), widen=[(11, 4), (5, 5), (5, 4), (5, 6)])
    # The wind cuts under the west rim. A short, downwind cap shelters the survey gear.
    s = Clearing('brass_hoodoos', 'brass_desert', '风蚀石伞', SAND)
    for x, z, h in [(4, 4, 7), (9, 6, 5)]:
        s.outcrop(x, z, SLAG, RUST, SILT, *([SAND] * (h - 4)), RUST, SAND)
        s.outcrop(x + 1, z, SLAG, RUST, SAND, CHIP)
        s.outcrop(x, z + 1, SLAG, SILT, CHIP)
        if h == 7:
            s.outcrop(x - 1, z, SLAG, CHIP)
        s.run(x - 1, h, z, 3, SAND)
        s.run(x - 1, h, z - 1, 2, SILT)
        s.run(x, h, z + 1, 2, SAND)
        s.put(x + 1, h - 1, z, 'ruins_firebrick_stairs#5')
        s.put(x, h + 1, z, CHIP)
    s.put(2, 7, 4, SILT)
    s.put(3, 7, 5, SAND)
    s.outcrop(6, 6, RUST, SILT, SAND, CHIP)
    s.outcrop(7, 6, SILT, SILT, SAND)
    s.outcrop(5, 6, SLAG, RUST, CHIP)
    s.outcrop(3, 5, SLAG, CHIP)
    s.outcrop(10, 4, RUST, PLATE, IRON)
    s.outcrop(10, 3, SILT, CHIP)
    s.outcrop(2, 3, SAND, CHIP)
    s.outcrop(8, 8, RUST, CHIP)
    s.patch(0, SILT, (1, 4), (3, 7), (4, 6), (5, 7), (6, 5), (6, 3), (8, 5), (9, 3), (11, 7))
    yield s.finish((9, 4), (4, 9), (4, 7), (8, 7), (8, 4), widen=[(5, 9), (5, 8), (7, 5), (8, 3)])

    # A low, one-block wind throat opens into a slanted, three-block leeward vault.
    s = Clearing('wind_window', 'brass_desert', '穿风石窗', RUST)
    for x, z, h in [(9, 4, 2), (8, 4, 3), (8, 5, 4), (8, 7, 3), (9, 7, 2),
                    (7, 3, 4), (7, 4, 5), (7, 7, 4), (7, 8, 2),
                    (6, 3, 5), (6, 7, 4), (5, 3, 4), (5, 7, 3), (4, 7, 2),
                    (3, 6, 1), (5, 2, 3), (6, 2, 2), (4, 1, 1)]:
        s.outcrop(x, z, SLAG, *([RUST] * (h - 1)), SAND)
    s.put(8, 3, 6, SILT)
    s.patch(4, SAND, (8, 6), (7, 5), (7, 6), (6, 6), (6, 5), (5, 5))
    s.patch(5, SILT, (7, 5), (6, 5), (6, 4), (5, 4))
    s.put(6, 4, 4, SAND)
    s.put(5, 4, 6, SAND)
    s.put(5, 4, 7, SILT)
    s.put(6, 3, 6, 'ruins_firebrick_stairs#6')
    s.put(5, 3, 4, 'ruins_firebrick_stairs#6')
    s.outcrop(2, 2, RUST, RUST, SAND)
    s.outcrop(3, 2, SILT, PLATE, 'ruins_pressure_gauge#5')
    s.outcrop(2, 4, RUST, CHIP)
    s.outcrop(10, 5, SILT, CHIP)
    s.patch(0, SAND, (10, 6), (8, 6), (7, 5), (5, 5), (4, 4), (3, 3), (8, 8))
    s.patch(0, SILT, (7, 6), (6, 5), (5, 4), (3, 5), (2, 6))
    yield s.finish((4, 2), (11, 6), (7, 6), (7, 5), (4, 5), (4, 3), widen=[(11, 7), (6, 6), (5, 6), (4, 6), (3, 3)])

    # A clogged grate. Broken radial burns reach past the split lip, towards the shut-off stem.
    s = Clearing('cinder_fumarole', 'swamp', '炭泥喷口', SHALE)
    for x, z, h in [(3, 4, 2), (4, 4, 3), (5, 3, 1), (6, 4, 2), (7, 4, 3),
                    (7, 5, 2), (6, 6, 3), (5, 7, 2), (4, 6, 1), (3, 6, 2)]:
        s.outcrop(x, z, SLAG, *([SOOT] * (h - 1)), SHALE)
    s.outcrop(5, 5, SLAG, 'ruins_masonry#8', GRATE)
    s.outcrop(8, 4, SOOT, SLAG, SHALE)
    s.outcrop(6, 5, SOOT, SLAG, PLATE)
    s.outcrop(4, 5, SOOT, SLAG, SHALE)
    s.outcrop(7, 7, PIPE, PIPE, VALVE, PIPE)
    s.outcrop(9, 7, SLAG, PLATE, SHALE)
    s.patch(0, SOOT, (3, 5), (1, 5), (5, 4), (5, 2), (5, 6), (5, 8),
            (2, 3), (3, 7), (2, 8), (6, 3), (7, 2), (8, 5), (9, 5), (11, 5), (7, 6), (8, 8))
    s.patch(1, CHIP, (5, 6), (5, 4))
    s.patch(0, SLAG, (2, 5), (5, 1), (6, 7), (4, 7), (7, 3), (8, 6), (10, 5), (9, 8))
    s.tufts((1, 4), (2, 7), (3, 2), (4, 9), (6, 8), (9, 2), (10, 6), (11, 4))
    yield s.finish((8, 7), (7, 1), (7, 3), (9, 3), (9, 6), (8, 6), widen=[(8, 1), (8, 2), (8, 5), (10, 4)])

    # Cypress knees curl around the dry side of a broken plank crossing.
    s = Clearing('mire_knees', 'swamp', '泥沼膝根', MOSS)
    for x, z, h, side in [(1, 5, 1, 0), (2, 5, 3, 0), (3, 5, 2, 1), (4, 4, 1, 0),
                         (5, 3, 3, 0), (6, 3, 4, 1), (7, 3, 2, 1), (8, 4, 1, 2),
                         (10, 4, 2, 2), (10, 5, 4, 3), (10, 6, 2, 3), (9, 7, 3, 1),
                         (8, 8, 1, 3), (7, 8, 2, 0), (6, 7, 3, 0), (5, 7, 4, 1),
                         (5, 8, 2, 2), (3, 8, 1, 0)]:
        s.outcrop(x, z, MOSS, *([STUMP] * (h - 1)), BARK + '#' + str(side))
    s.run(2, 0, 7, 3, ROOT)
    # The broken knee used to block the diagonal back from the chest. Its branch now arches
    # over a second line of two-block clearance, rooted in the south row.
    s.patch(0, ROOT, (5, 6), (6, 6))
    s.put(5, 3, 6, BOLE)
    s.outcrop(6, 8, MOSS, SPLIT)
    s.outcrop(7, 7, MOSS, PLATE, 'ruins_riveted_plate_slab')
    s.patch(0, ROOT, (4, 6), (4, 5), (5, 5), (8, 7))
    s.patch(0, STONE, (6, 5), (7, 4), (8, 6), (9, 6))
    s.patch(3, LEAF, (2, 4), (3, 4), (5, 8), (6, 8), (9, 5))
    s.patch(4, LEAF, (6, 2), (7, 2), (10, 4))
    s.tufts((1, 4), (2, 6), (4, 3), (4, 8), (6, 4), (7, 9), (8, 3), (9, 4), (10, 8), (11, 5))
    yield s.finish((8, 7), (1, 7), (4, 7), (4, 5), (8, 5), (8, 6), widen=[(1, 8), (5, 6), (6, 6), (7, 6), (7, 4), (9, 6)])
    # Two surviving bollards catch a long trunk obliquely. Walk round the loose stern chain.
    s = Clearing('driftwood_snarl', 'lake', '缆桩浮木', STONE)
    s.outcrop(3, 3, MOSS, STUMP, STUMP, IRON, STUMP, PLATE)
    s.outcrop(9, 6, STONE, STUMP, IRON, STUMP, PLATE)
    s.put(2, 5, 3, PLATE)
    s.put(9, 4, 5, PLATE)
    for y in range(1, 5):
        s.put(2, y, 3, CHAIN)
    for y in range(1, 4):
        s.put(9, y, 5, CHAIN)
    for x, z, n in [(2, 4, 4), (5, 5, 3), (7, 6, 2)]:
        s.run(x, 1, z, n, LOG)
    s.outcrop(8, 6, MOSS, LOG, LOG, BARK + '#1')
    s.run(6, 2, 5, 3, LOG)
    s.put(6, 1, 4, BOLE)
    s.outcrop(5, 6, STONE, SPLIT)
    s.outcrop(4, 3, STONE, LOG, BARK + '#1')
    s.outcrop(7, 2, MOSS, STUMP, FENCE)
    s.patch(0, ROOT, (7, 3), (8, 3), (9, 4), (10, 7))
    s.patch(0, SAND, (2, 5), (3, 6), (4, 7), (6, 6), (7, 7), (8, 8), (9, 8), (11, 7))
    s.tufts((1, 3), (3, 5), (5, 3), (6, 7), (8, 2), (8, 7), (10, 3), (11, 6))
    yield s.finish((7, 3), (9, 9), (9, 7), (10, 7), (10, 4), (8, 4), (8, 3), widen=[(10, 9), (10, 8), (11, 5), (9, 3)])

    # The moss line at y=2 joins separate stacks. Above it the caprock has split and rolled inland.
    s = Clearing('strand_stones', 'lake', '潮痕叠石', SAND)
    for x, z, h in [(2, 5, 2), (3, 6, 4), (3, 7, 5), (4, 6, 3), (4, 8, 2),
                    (5, 3, 3), (6, 3, 5), (7, 4, 4), (6, 4, 2),
                    (7, 6, 3), (8, 7, 5), (9, 7, 4), (9, 6, 3), (10, 6, 2)]:
        s.outcrop(x, z, STONE, STONE, MOSS, *([SAND] * (h - 2)))
    s.patch(5, STONE, (2, 7), (3, 7), (5, 3), (6, 3), (8, 7), (9, 7))
    s.patch(4, STONE, (7, 4), (7, 3), (3, 6))
    s.outcrop(6, 7, STONE, IRON, MOSS, FENCE)
    s.outcrop(6, 8, SAND, 'ruins_riveted_plate_slab')
    s.outcrop(9, 4, STONE, STONE)
    s.outcrop(1, 6, MOSS, STONE)
    s.patch(0, MOSS, (4, 7), (5, 6), (6, 5), (8, 4), (10, 4))
    s.patch(0, STONE, (3, 4), (4, 4), (5, 5), (7, 5), (7, 2), (9, 3), (10, 5))
    s.tufts((2, 4), (3, 8), (4, 3), (5, 8), (6, 2), (8, 6), (9, 8), (11, 5))
    yield s.finish((4, 7), (11, 3), (8, 3), (8, 5), (5, 5), (5, 7), widen=[(11, 2), (8, 2), (9, 5), (6, 6)])

    # Sun-bleached staff, alternately pale and black. A tongue of silt climbs over its lower bands.
    s = Clearing('silt_gauge', 'rivers', '淤埋水尺', STONE)
    s.outcrop(6, 5, IRON, SAND, IRON, SAND, IRON, SAND, IRON, 'ruins_masonry#9')
    s.outcrop(6, 4, SILT, RUST, SAND, 'ruins_pressure_gauge#2')
    s.put(5, 6, 5, PLATE)
    s.put(7, 4, 5, PLATE)
    for x, z, h in [(3, 5, 1), (4, 5, 3), (4, 6, 2), (4, 7, 1),
                    (6, 6, 2), (7, 6, 3), (7, 5, 3), (7, 4, 2), (7, 3, 1),
                    (8, 7, 2), (8, 6, 2), (8, 5, 2), (8, 4, 1),
                    (9, 7, 2), (9, 6, 1), (9, 5, 1), (10, 7, 1)]:
        s.outcrop(x, z, STONE, *([SILT] * (h - 1)), CHIP)
    s.outcrop(8, 8, STONE, PLATE, IRON)
    s.patch(0, SAND, (2, 5), (2, 6), (3, 7), (4, 8), (5, 6), (5, 4), (6, 3),
            (7, 2), (8, 3), (9, 4), (10, 5), (11, 7), (9, 8), (8, 9))
    s.patch(0, SILT, (3, 4), (4, 4), (5, 5), (6, 7), (7, 7))
    yield s.finish((7, 8), (3, 1), (3, 4), (5, 4), (5, 7), (7, 7), widen=[(2, 1), (2, 3), (4, 3), (6, 8)])

    # West-facing outfall, open through the broken bars. Scour fans out into three eroded tongues.
    s = Clearing('stranded_sluice', 'rivers', '搁浅泄洪管', SLAG)
    for x in range(6, 11):
        s.outcrop(x, 4, SLAG, PLATE)
        for z in (3, 5):
            s.outcrop(x, z, STONE, SLAG, IRON if x in (6, 9) else PLATE, SLAG)
        s.put(x, 3, 4, PLATE)
    s.run(7, 2, 4, 4, PIPE + '#4')
    s.outcrop(9, 4, PIPE, PIPE, PIPE, PIPE, VALVE)
    # Keep the snapped railing on the far lip. On this side the exposed foundation carries
    # the full walk to the maintenance hatch, without a fence collision beyond the upper step.
    s.outcrop(6, 2, STONE, SLAG, STONE, CHIP)
    s.outcrop(7, 2, STONE, STONE, CHIP)
    s.patch(0, STONE, (6, 6), (7, 6))
    s.outcrop(10, 6, SLAG, IRON, PLATE)
    s.outcrop(10, 7, STONE, CHIP)
    s.outcrop(5, 3, STONE, SLAG, 'ruins_iron_catwalk_fence')
    s.outcrop(5, 5, STONE, SLAG, CHIP)
    s.outcrop(4, 5, SHALE, SLAG, PLATE)
    s.outcrop(4, 3, STONE, 'ruins_iron_catwalk_fence')
    s.outcrop(5, 4, SOOT, GRATE)
    s.outcrop(3, 4, STONE, 'ruins_riveted_plate_slab')
    s.outcrop(2, 3, SLAG, CHIP)
    s.patch(0, STONE, (4, 6), (3, 6))
    s.patch(0, SOOT, (4, 4), (3, 3), (2, 2), (3, 5), (2, 5), (1, 6), (5, 6), (4, 7))
    s.patch(0, SHALE, (1, 4), (2, 4), (4, 3), (3, 2), (2, 6), (3, 7), (4, 8), (5, 7))
    s.patch(0, STONE, (1, 2), (1, 5), (2, 7), (4, 2), (5, 2), (6, 7), (7, 8), (8, 7))
    apron = [(x, z) for x in range(1, 8) for z in (6, 7)]
    yield s.finish((9, 6), (1, 6), (3, 6), (3, 8), (8, 8), (8, 6), widen=[*apron, (9, 7)])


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
    ex, ez = scene.entry
    x, z = scene.cache
    ax, az = scene.approach
    placement = dict(category='nature', biome=scene.biome, entrance=[ex, 0, ez], layout='natural-prefab')
    chest = dict(id=identity + '-cache', x=x, y=1, z=z, role='chest', approach=[ax, 1, az],
                 facing=scene.facing, material=scene.blocks[x, 1, z], unlockMode='direct',
                 tierMin=1, tierMax=2, runtimeEnabled=True)
    metadata = dict(id=identity, name=scene.name, category='nature', size=nominal, futurePlacement=placement,
                    surfaceEntrance=dict(x=ex, z=ez, topY=0), lootPlan7=[chest], spawns=[], spawnerPlan=[])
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
            for old in table:
                if old['id'] == s.identity:
                    old.update(row)
                    break
            else:
                table.append(row)
    catalog.write_bytes(encoded(data))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=BASE)
    generate(parser.parse_args().base)
