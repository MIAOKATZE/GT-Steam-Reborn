"""Check the V4 worldgen sample used by the structure viewer."""
import gzip
import hashlib
import json
import unittest
from collections import Counter, deque
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2] / "src/main/resources/assets/gtsr/remaster"


class RoyalCourtTest(unittest.TestCase):
    def read(self, entry):
        raw = gzip.decompress((ROOT / entry["file"]).read_bytes())
        self.assertEqual(hashlib.sha256(raw).hexdigest(), entry["sha256"], entry["file"])
        return json.loads(raw)

    def test_attachments_and_load_bearing_paths(self):
        catalog = json.loads((ROOT / "catalog.json").read_bytes())
        source, = (s for s in catalog["prefabs"] if s["id"] == "forgotten_lake_court" and s["variant"] == 0)
        tree = self.read(source)
        meta = tree["metadata"]
        self.assertEqual(meta["layoutVersion"], 4)
        xmin, ymin, zmin = tree["min"]
        width, height, depth = tree["extent"]
        # Pad every face so the six neighbour offsets never wrap around an edge.
        row = width + 2
        plane = row * (depth + 2)
        offsets = (1, -1, row, -row, plane, -plane)
        size = plane * (height + 2)
        palette = [name.split("#")[0] for name in tree["palette"]]
        nodes = {"gtsr:SealedChest": 43, "gtsr:draft6_spawner_fragile": 8}
        natural = {"gtsr:ProsperityZenithLog", "gtsr:ProsperityJadeLeaves"}

        def index(x, y, z):
            return x - xmin + 1 + (z - zmin + 1) * row + (y - ymin + 1) * plane

        def position(i):
            y, r = divmod(i, plane)
            z, x = divmod(r, row)
            return x + xmin - 1, y + ymin - 1, z + zmin - 1

        def flood(grid):
            # A railing hanging just above a post or a flight only touching the next by an edge is disconnected.
            start = index(meta["ax"], meta["y0"] + 1, meta["az"])
            self.assertTrue(grid[start], "Tree base missing")
            todo = deque([start])
            grid[start] = 0
            while todo:
                i = todo.popleft()
                for delta in offsets:
                    j = i + delta
                    if grid[j]:
                        grid[j] = 0
                        todo.append(j)

        blocks, beams = bytearray(size), bytearray(size)
        supports = {}
        lights = set()
        for piece in tree["slices"]:
            for x, y, z, length, code in self.read(piece):
                material = palette[code]
                if material == "minecraft:air":
                    continue
                self.assertNotIn("mob_spawner", material)
                i = index(x, y, z)
                blocks[i:i + length] = bytes([1 if material in natural else 2]) * length
                if tree["palette"][code] == "gtsr:royal_amber_lattice#0":
                    lights.update(range(i, i + length))
                if material in nodes:
                    for j in range(i, i + length):
                        supports[j - plane] = material
                elif material == "gtsr:ProsperityZenithLog" or (
                    material.startswith("gtsr:royal_") and not material.endswith(
                        ("_fence", "_slab", "_pane", "_flower", "_fern")
                    )
                ):
                    beams[i:i + length] = b"\x01" * length
        self.assertEqual(Counter(supports.values()), nodes)
        self.assertEqual(blocks.count(1) + blocks.count(2), tree["solidCount"])

        # Bound the open-air path to a permanent lamp. Confirm actual night lighting in MiaoTestLab.
        def check_light(x, y, z, limit):
            frontier = {index(x, y, z)}
            seen = set(frontier)
            for _ in range(limit):
                adjacent = {i + d for i in frontier for d in offsets} - seen
                if not lights.isdisjoint(adjacent):
                    return
                frontier = {i for i in adjacent if not blocks[i]}
                seen.update(frontier)
            self.fail(f"No lamp within {limit} steps of {(x, y, z)}")

        actors = [n for n in meta["nodes"] if n["role"] in ("guard", "boss")]
        self.assertEqual(Counter(n["role"] for n in actors), {"guard": 32, "boss": 1})
        for node in actors:
            check_light(node["x"], node["y"], node["z"], 14)
        ax, az, base = meta["ax"], meta["az"], meta["y0"]
        check_light(ax - 12, base + 21, az, 8)
        for side in (-3, 3):
            check_light(ax + 15, base + meta["trunkH"] + 4, az + side, 6)
        flood(blocks)
        loose = blocks.find(2)
        if loose >= 0:
            self.fail(f"Detached structure block at {position(loose)}")
        # No reliance on loot, leaves or furniture to connect the branch walks to the trunk.
        self.assertEqual([position(i) for i in supports if not beams[i]], [])
        flood(beams)
        self.assertEqual([position(i) for i in supports if beams[i]], [])
