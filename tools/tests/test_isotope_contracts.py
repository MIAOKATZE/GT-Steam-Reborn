"""Offline contracts for the isotope data shipped in the runtime JAR."""
import collections
import itertools
import json
from pathlib import Path
import struct
import unittest


ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/gtsr"
ROOT = ASSETS / "isotope"


def read(name):
    return json.loads((ROOT / (name + ".json")).read_text(encoding="utf-8"))


class IsotopeContracts(unittest.TestCase):
    def test_internal_materials_can_start_and_have_consumers(self):
        # Reachability only. External GTNH stacks are supplied, and chance outputs are possible.
        materials = read("materials")
        internal = {s["key"] for k in ("fluids", "powders", "decays") for s in materials[k]}
        rules = [({p["key"] for p in r["inputs"]} & internal, {p["key"] for p in r["outputs"]} & internal)
                 for r in read("recipes")]
        rules.extend(({s["key"]}, {s["target"]} & internal) for s in materials["decays"])
        available = set()
        while True:
            before = len(available)
            for required, outputs in rules:
                if required <= available:
                    available.update(outputs)
            if len(available) == before:
                break
        # Plutonium separation now yields Rh-103 directly. Only pre-upgrade stock uses this recipe.
        self.assertEqual(internal - available, {"nuclide_putarget"})
        legacy, = (r for r in read("recipes") if any(p["key"] == "nuclide_putarget" for p in r["inputs"]))
        self.assertEqual(legacy["outputs"], [{"key": "nuclide_rh103", "amount": 3}])
        # Coolants are metered by the machine itself, outside the recipe input slots.
        cooled = {r["cold"] for r in read("reactor")["cooling"]}
        media = {s["key"] for s in materials["fluids"] if s["name"] in cooled}
        self.assertEqual(internal - set.union(*(required for required, _ in rules)), media)

    def test_component_pages_match_activated_routes_and_coolants(self):
        cooling = read("reactor")["cooling"]
        keys = {}
        for locale in ("zh_CN", "en_US"):
            doc = json.loads((ASSETS / "tooltip" / (locale + ".json")).read_text(encoding="utf-8"))
            for machine in ("SingularityNeutronSource", "SingularityFluidFuelReactor"):
                item, = (e for e in doc["items"] if e["owner"].get("machine") == machine)
                tiers = item["tiers"]
                for tier in ("quick", "common", "detail"):
                    self.assertTrue(any("[item:gtsr:HubTerminal@0|" in line.get("text", "") for line in tiers[tier]))
                tables = [b["rows"] for b in tiers["detail"] if b["type"] == "table"]
                for tier in ("common", "detail"):
                    plots = [b for b in tiers[tier] if b["type"] == "curve"]
                    self.assertEqual(len(plots), 3)
                    self.assertTrue(all(b["probe"] == b["xMax"] for b in plots))
                if machine == "SingularityNeutronSource":
                    common, = tables
                    self.assertEqual([b["yMax"] for b in plots], [2, 6528, 208896])
                    self.assertEqual([b["series"][0]["model"] for b in plots],
                                     ["activationFactor", "activationLane", "activationFull"])
                    self.assertEqual([row[1:] for row in common],
                                     [[str(n), str(min(1200, n + 200))] for n in range(200, 1201, 200)])
                else:
                    modes, examples, common, detail = tables
                    self.assertEqual([b["yMax"] for b in plots], [8400000, 5320000, 5040])
                    self.assertEqual(len(modes), 3)
                    self.assertEqual(len(examples), 4)
                    self.assertEqual([row[1:] for row in detail],
                                     [[f"×{1 + c['bonus'] / 100:g}", f"{c['flow']}%"] for c in cooling])
                    self.assertEqual({row[1] for row in common},
                                     {f"×{r['multiplier']}" for r in read("recipes") if r["map"] == "reactor"})
            lines = (ASSETS / "lang" / (locale + ".lang")).read_text(encoding="utf-8").splitlines()
            keys[locale] = {line.split("=")[0] for line in lines if line.startswith(("gtsr.iso.", "gtsr.nuclide.ui."))}
            self.assertTrue({f"gtsr.iso.steam.{i}" for i in range(6)} <= keys[locale])
        self.assertEqual(keys["en_US"], keys["zh_CN"])

    def test_identity_and_dependency_order(self):
        data = read("materials")
        self.assertEqual({k: len(v) for k, v in data.items()},
                         dict(fluids=272, powders=205, decays=123, metals=18))
        specs = list(itertools.chain.from_iterable(data.values()))
        for field in ("key", "name"):
            self.assertEqual(len(specs), len({s[field].lower() for s in specs}))
        self.assertEqual({s["id"] for s in data["metals"]}, set(range(22000, 22018)))
        self.assertEqual(sum(len(s["forms"]) for s in data["metals"]), 114)
        self.assertEqual(sum(bool(s["radiation"]) for s in data["fluids"]), 91)
        bound = {s["key"] for s in data["powders"]}
        for spec in data["decays"]:
            if ":" not in spec["target"]:
                self.assertIn(spec["target"], bound, spec)
            self.assertTrue(0 < 320 * spec["seconds"] <= 2**31 - 1)
            bound.add(spec["key"])

    def test_native_and_custom_maps(self):
        rows = read("recipes")
        self.assertEqual(len(rows), 650)
        self.assertEqual(len({r["id"] for r in rows}), len(rows))
        self.assertEqual({a["id"] for a in read("reactor")["assembly"]}, {"shield", "constraint", "crown_casting"})
        self.assertEqual([r["id"] for r in rows if r["map"] == "assemblerRecipes"], ["gtsr:isotope/device-box"])
        self.assertNotIn("singularity_neutron_source", {p["key"] for r in rows for p in r["outputs"]})
        counts = collections.Counter(r["map"] for r in rows)
        self.assertEqual([counts[k] for k in ("reactor", "stellar", "activation")], [24, 37, 160])
        windows = collections.defaultdict(list)
        chances = collections.Counter()
        for r in rows:
            if r["map"] != "activation":
                continue
            hi, lo = divmod(r["nke_range"], 10000)
            self.assertTrue(30 <= lo <= hi <= 1200)
            self.assertEqual((lo - 1) // 200, (hi - 1) // 200)
            self.assertEqual(r["eut"], (240, 960, 3840, 15360, 61440, 245760)[(hi - 1) // 200])
            source, = r["inputs"]
            result, = r["outputs"]
            self.assertEqual(source["amount"], result["amount"])
            liquid = source.get("fluid", False)
            self.assertEqual(liquid, result.get("fluid", False))
            p = result.get("chance", 10000)
            self.assertTrue(0 < p < 9500 or p == 10000)
            chances[liquid, p < 10000] += 1
            windows[source["key"]].append((lo, hi))
        self.assertEqual(chances[False, True], 41)
        self.assertEqual(chances[True, True], 11)
        self.assertEqual(chances[True, False], 8)
        self.assertEqual({k: sorted(v) for k, v in windows.items() if len(v) > 1}, {
            "nuclide_ag107": [(220, 260), (620, 780)],
            "nuclide_zn69": [(100, 140), (280, 320)],
            "msr_technetium_99": [(220, 260), (520, 570)],
            "nuclide_cd112": [(220, 260), (520, 570)],
        })

    def test_fuel_animation_follows_reactor_role(self):
        expected = {}
        for recipe in read("recipes"):
            inputs, outputs = recipe["inputs"], recipe["outputs"]
            if recipe["map"] == "reactor":
                expected[inputs[0]["key"]] = "ridge" if "critical" in recipe["id"] else "flow"
                expected[outputs[0]["key"]] = "roll"
                if len(inputs) == 3:
                    expected[inputs[2]["key"]] = expected[outputs[2]["key"]] = "suspension"
            if recipe["id"].endswith(("/split", "-split")) and recipe["id"].startswith("gtsr:ev-salt/"):
                self.assertEqual(inputs[1], {"key": "helium", "amount": inputs[1]["amount"], "fluid": True})
                expected[outputs[0]["key"]] = "roll"
        actual = {s["key"]: s["texture"] for s in read("materials")["fluids"] if "texture" in s}
        self.assertEqual(actual, expected)
        self.assertEqual(collections.Counter(actual.values()), dict(flow=6, ridge=6, suspension=12, roll=12))
        for style, frames in dict(flow=20, ridge=20, suspension=24, roll=16).items():
            png = ASSETS / f"textures/blocks/fluids/isotope/{style}.png"
            self.assertEqual(struct.unpack(">II", png.read_bytes()[16:24]), (16, 16 * frames))
            animation = json.loads(png.with_suffix(".png.mcmeta").read_text())["animation"]
            if "frames" in animation:
                self.assertEqual([f["index"] for f in animation["frames"]], list(range(frames)))
                self.assertTrue(all(f["time"] > 0 for f in animation["frames"]))
            else:
                self.assertEqual(animation["frametime"], 2)

    def test_recovery_byproducts_and_activation(self):
        rows = {r["id"]: r for r in read("recipes")}
        for source, alloy, key in (("enq-assay-tail-s2", "duranos", "nuclide_os184"),
                                   ("tib-trace-s2", "matrix", "nuclide_pt190_molten")):
            product, = (p for p in rows["gtsr:ev-salt/" + source]["outputs"] if p["key"] == key)
            self.assertNotIn("chance", product)
            self.assertIn(key, {p["key"] for p in rows[f"gtsr:metals/{alloy}-abs"]["inputs"]})
            self.assertFalse(any(p["key"] == key for r in rows.values() if r["map"] == "activation"
                                 for p in r["outputs"]))
        osmium = rows["gtsr:isotope/convert-activate-os190"]
        self.assertEqual(osmium["nke_range"], 9800820)
        self.assertEqual(osmium["outputs"], [{"key": "nuclide_os191", "amount": 1, "chance": 2500}])

    def test_structure_and_motion(self):
        rows = (ROOT / "reactor.shape").read_text(encoding="ascii").splitlines()
        self.assertEqual(len(rows), 56 * 45)
        self.assertEqual({len(row) for row in rows}, {56})
        self.assertEqual(rows[15 * 45 + 43][27], "~")
        shape = collections.Counter("".join(rows))
        self.assertEqual([shape[ch] for ch in "~EIWLORV"], [1] * 7 + [32])
        motion = read("motion")
        self.assertEqual(len(motion["groups"]), 8)
        seen = set()
        for group in motion["groups"]:
            for member in group["members"]:
                pos = tuple(member[k] for k in "xyz")
                self.assertNotIn(pos, seen)
                seen.add(pos)
                x, y, z = pos
                self.assertNotEqual(rows[(z + 15) * 45 + 43 - y][x + 27], ".")
                self.assertLess(member["accepted"], len(motion["materials"]))
        self.assertEqual(len(seen), 2248)

    def test_ctmx_masks_and_resolution(self):
        tiles = ASSETS / "textures/blocks/isotope"
        masks = {m for m in range(256) if all(not m & bit or m & pair == pair
                 for bit, pair in [(16, 5), (32, 6), (64, 9), (128, 10)])}
        expected = {f"{m}_{face}_{mask}.png" for m, face, mask in itertools.product(range(3), range(3), masks)}
        self.assertEqual(len(expected), 423)
        self.assertEqual({p.name for p in tiles.glob("*.png")}, expected)
        for name in expected:
            raw = (tiles / name).read_bytes()
            self.assertEqual(struct.unpack(">II", raw[16:24]), (16, 16), name)
