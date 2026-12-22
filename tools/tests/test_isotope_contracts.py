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
    def test_retired_materials_have_no_live_recipes(self):
        ledger = json.loads((ASSETS / "industrial/r6-recipes.json").read_text(encoding="utf-8"))
        retired = {m["id"]: m["phase"] for m in ledger["materials"] if m.get("retired")}
        self.assertEqual(collections.Counter(retired.values()), {"fluid": 7, "gas": 8})
        self.assertFalse({p["id"] for r in ledger["recipes"] for p in r["inputs"] + r["outputs"]} & retired.keys())
        self.assertEqual({m["key"] for m in read("materials")["powders"] if m.get("legacy")},
                         {"nuclide_putarget"})
        for locale in ("en_US", "zh_CN"):
            entries = (ASSETS / "lang" / (locale + ".lang")).read_text(encoding="utf-8").splitlines()
            keys = collections.Counter(line.partition("=")[0] for line in entries)
            for m in ledger["materials"]:
                if m["phase"] != "dust":
                    self.assertEqual(keys["fluid." + m["name"]], 1, m["name"])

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
        # Plutonium separation now yields Rh-103 directly; nuclide_putarget stays registered only for save compatibility.
        retired = {s["key"] for s in materials["fluids"] if s.get("legacy")}
        self.assertEqual(len(retired), 7)
        self.assertEqual(internal - available, retired | {"nuclide_putarget"})
        self.assertEqual({p["key"] for r in read("recipes") if r.get("legacy")
                          for p in r["inputs"] if p["key"] in retired}, retired)
        self.assertFalse(any(p["key"] in retired for r in read("recipes") for p in r["outputs"]))
        self.assertFalse(any(p["key"] == "nuclide_putarget" for r in read("recipes") for p in r["inputs"]))
        # Coolants are metered by the machine itself, outside the recipe input slots.
        cooled = {r["cold"] for r in read("reactor")["cooling"]}
        media = {s["key"] for s in materials["fluids"] if s["name"] in cooled}
        self.assertEqual(len(media), 4)
        consumed = set.union(*(required for required, _ in rules))
        self.assertEqual(internal - consumed, {"msr_high_pressure_liquid_hydrogen", "heavywater", "high_purity_hydrogen", "nuclide_putarget"})
        self.assertEqual(media - consumed, {"msr_high_pressure_liquid_hydrogen"})

    def test_component_pages_match_activated_routes_and_coolants(self):
        cooling = read("reactor")["cooling"]
        keys = {}
        for locale in ("zh_CN", "en_US"):
            doc = json.loads((ASSETS / "tooltip" / (locale + ".json")).read_text(encoding="utf-8"))
            for machine in ("SingularityNeutronSource", "SingularityProtonSource", "DecayWarehouse", "SingularityFluidFuelReactor"):
                item, = (e for e in doc["items"] if e["owner"].get("machine") == machine)
                tiers = item["tiers"]
                for tier in ("quick", "common", "detail"):
                    self.assertTrue(any("[item:gtsr:HubTerminal@0|" in line.get("text", "") for line in tiers[tier]))
                tables = [b["rows"] for b in tiers["detail"] if b["type"] == "table"]
                if machine == "DecayWarehouse":
                    for value, speed, critical in tables[0]:
                        n = int(value.replace(",", ""))
                        factor = 16 + 4 * (n.bit_length() - 1)
                        self.assertEqual((speed, critical), (f"×{factor}", f"×{4 * factor}"))
                    continue
                for tier in ("common", "detail"):
                    plots = [b for b in tiers[tier] if b["type"] == "curve"]
                    self.assertEqual(len(plots), 3)
                    self.assertTrue(all(b["probe"] == b["xMax"] for b in plots))
                if machine == "SingularityNeutronSource":
                    common, supply = tables
                    self.assertEqual([row[-1] for row in supply],
                                     ["20", "10", "20", "10", "20", "40"])
                    self.assertEqual([b["yMax"] for b in plots], [2, 6528, 208896])
                    self.assertEqual([b["series"][0]["model"] for b in plots],
                                     ["activationFactor", "activationLane", "activationFull"])
                    self.assertEqual([row[1:] for row in common],
                                     [[str(n), str(min(1200, n + 200))] for n in range(200, 1201, 200)])
                elif machine == "SingularityProtonSource":
                    common, supply = tables
                    ends = [35, 100, 300, 700, 1200, 2000]
                    self.assertEqual([row[1:] for row in common],
                                     [[str(n), str(m)] for n, m in zip(ends, ends[1:] + [2000])])
                    self.assertEqual([row[-1] for row in supply],
                                     ["10", "20", "40", "80", "160", "320"])
                    self.assertEqual([b["yMax"] for b in plots], [2, 26112, 835584])
                    self.assertEqual([b["series"][0]["model"] for b in plots],
                                     ["protonFactor", "protonLane", "protonFull"])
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
                         dict(fluids=339, powders=240, decays=142, metals=18))
        specs = list(itertools.chain.from_iterable(data.values()))
        for field in ("key", "name"):
            self.assertEqual(len(specs), len({s[field].lower() for s in specs}))
        self.assertEqual({s["id"] for s in data["metals"]}, set(range(22000, 22018)))
        self.assertEqual(sum(len(s["forms"]) for s in data["metals"]), 114)
        self.assertEqual(sum(bool(s["radiation"]) for s in data["fluids"]), 114)
        bound = {s["key"] for s in data["powders"]}
        for spec in data["decays"]:
            if ":" not in spec["target"]:
                self.assertIn(spec["target"], bound, spec)
            self.assertTrue(0 < 320 * spec["seconds"] <= 2**31 - 1)
            bound.add(spec["key"])

    def test_native_and_custom_maps(self):
        rows = read("recipes")
        self.assertEqual(sum(not r.get("legacy") for r in rows), 1145)
        self.assertEqual(sum(bool(r.get("legacy")) for r in rows), 7)
        self.assertEqual(len({r["id"] for r in rows}), len(rows))
        self.assertEqual({a["id"] for a in read("reactor")["assembly"]}, {"shield", "constraint", "crown_casting"})
        self.assertEqual({r["id"] for r in rows if r["map"] == "assemblerRecipes"}, {
            "gtsr:isotope/device-box", "gtsr:isotope/device-decay-warehouse", "gtsr:isotope/r4-anchor",
            "gtsr:stellar/p2-crit-stellar-anchor", "gtsr:assembler/r6-synth-critical-singularity"})
        self.assertEqual([(a["circuit"], a["amount"], a["ticks"]) for a in read("reactor")["assembly"]],
                         [(21, 16, 400), (22, 8, 600), (23, 16, 400)])
        counts = collections.Counter(r["map"] for r in rows)
        self.assertEqual([counts[k] for k in ("reactor", "stellar", "activation", "proton", "fusionRecipes", "decay")],
                         [24, 58, 209, 65, 82, 145])
        windows = collections.defaultdict(list)
        chances = collections.Counter()
        for r in rows:
            if r["map"] not in ("activation", "proton"):
                continue
            proton = r["map"] == "proton"
            hi, lo = divmod(r["pke_range" if proton else "nke_range"], 10000)
            bounds = (35, 100, 300, 700, 1200, 2000) if proton else range(200, 1201, 200)
            self.assertTrue((2 if proton else 30) <= lo <= hi <= bounds[-1])
            band = next(i for i, end in enumerate(bounds) if lo <= end)
            self.assertLessEqual(hi, bounds[band])
            self.assertEqual(r["eut"], (960 if proton else 240) * 4 ** band)
            self.assertTrue(r["reaction"]["formula"] and r["reaction"]["type"])
            self.assertIn(len(r["inputs"]), (1, 2) if proton else (1,))
            self.assertIn(len(r["outputs"]), (1, 2))
            for source in r["inputs"]:
                windows[r["map"], source["key"], source.get("meta", 0)].append((lo, hi))
            for result in r["outputs"]:
                chance = result.get("chance", 10000)
                self.assertTrue(0 < chance <= 9500 or chance == 10000)
                if not proton:
                    chances[result.get("fluid", False), chance < 10000] += 1
            if len(r["outputs"]) == 1:
                source, = r["inputs"]
                result, = r["outputs"]
                if source.get("fluid") == result.get("fluid"):
                    self.assertEqual(source["amount"], result["amount"])
                else:
                    volume = source if source.get("fluid") else result
                    self.assertEqual(volume["amount"], {
                        "nuclide_hg194": 144,
                        "molten.curium": 144,
                        "molten.metastable oganesson": 144,
                        "msr_helium_4": 2000,
                    }.get(volume["key"], 1000))
        self.assertEqual(chances, {(False, True): 49, (True, True): 11, (True, False): 27, (False, False): 142})
        for key, spans in windows.items():
            ordered = sorted(spans)
            for left, right in zip(ordered, ordered[1:]):
                self.assertLess(left[1], right[0], key)
        original = {
            "nuclide_ag107": [(220, 260), (620, 780)],
            "nuclide_zn69": [(100, 140), (280, 320)],
            "msr_technetium_99": [(220, 260), (520, 570)],
            "nuclide_cd112": [(220, 260), (520, 570)],
        }
        for key, spans in original.items():
            self.assertEqual(sorted(windows["activation", key, 0]), spans)

    def test_isotope_conversions_and_delivery(self):
        rows = read("recipes")
        melts, recoveries, outputs = {}, {}, set()
        for r in rows:
            if not r["id"].startswith("gtsr:fusion/"):
                continue
            product, = r["outputs"]
            if r["map"] == "fusionRecipes":
                self.assertEqual(set(r["reaction"]), {"formula"})
                self.assertNotIn(product["key"], outputs)
                outputs.add(product["key"])
                self.assertTrue(product["fluid"])
            elif r["map"] == "fluidSolidifierRecipes":
                circuit, liquid = r["inputs"]
                self.assertEqual(circuit, {"key": "gregtech:gt.integrated_circuit", "meta": 1, "amount": 0})
                self.assertEqual((liquid["amount"], product["amount"]), (144, 1))
                recoveries[liquid["key"]] = product["key"]
            else:
                self.assertEqual(r["map"], "fluidExtractionRecipes")
                dust, = r["inputs"]
                self.assertEqual((dust["amount"], product["amount"]), (1, 144))
                melts[product["key"]] = dust["key"]
        self.assertEqual((len(melts), len(outputs)), (55, 69))
        self.assertEqual(melts, recoveries)
        self.assertEqual(outputs & melts.keys(), {"molten_" + k for k in ("gd148", "dy162", "yb174", "os184", "pt192")})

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

    def test_stellar_cycles_and_reaction_type_coverage(self):
        import re
        recipes = read("recipes")
        valid_modes = {"风核轰入", "高通量辐照", "γ裂解", "临界直构"}
        for r in recipes:
            if r["map"] == "stellar":
                self.assertEqual(r["ticks"], 400, r["id"])
                self.assertEqual(r["eut"], 0, r["id"])
                self.assertIn(r.get("mode"), valid_modes, r["id"])
                self.assertIn(len(r["inputs"]), (1, 2), r["id"])
                self.assertIn(len(r["outputs"]), (1, 2), r["id"])
                self.assertFalse(r["inputs"][0].get("fluid"), r["id"])
                self.assertEqual(r["inputs"][0]["amount"], 1, r["id"])
                for p in r["outputs"]:
                    self.assertEqual(p.get("chance", 10000), 10000, r["id"])
                    self.assertEqual(p["amount"], 1000 if p.get("fluid") else 1, r["id"])

        fe = (Path(__file__).resolve().parents[2] / "src/main/java/com/miaokatze/gtsr/common/isotope/IsotopeFrontend.java").read_text(encoding="utf-8")
        mapped = dict(re.findall(r'case "([^"]+)" -> "([^"]+)";', fe))
        used_types = {r["reaction"]["type"] for r in recipes if r.get("reaction") and r["reaction"].get("type")}
        self.assertEqual(used_types - set(mapped), set(), "Unmapped reaction.type in IsotopeFrontend.java")

        for lang in ("zh_CN.lang", "en_US.lang"):
            text = (ASSETS / "lang" / lang).read_text(encoding="utf-8")
            keys = {line.split("=", 1)[0] for line in text.splitlines() if "=" in line}
            for rtype in used_types:
                self.assertIn("gtsr.recipe.reaction." + mapped[rtype], keys, (lang, rtype))
