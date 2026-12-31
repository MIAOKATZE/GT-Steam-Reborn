"""Offline contracts for the isotope data shipped in the runtime JAR."""
import collections
import itertools
import json
from pathlib import Path
import struct
import unittest

from tools.isotope_recipes import convert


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
        self.assertEqual(internal - consumed - media, {"heavywater", "high_purity_hydrogen", "nuclide_putarget"})
        self.assertTrue(media.isdisjoint(consumed))

    def test_workbench_native_ores_do_not_pin_provider_metadata(self):
        for key in ("dustCryotheum", "circuitMAX"):
            slot = dict(kind="item", oreDictionary=key, registry="example:provider", meta=42, amount=1)
            page = dict(style="gt.recipe.vacuumfreezer", ticks=200, eut=30720, inputs=[slot], outputs=[slot])
            row, = convert({"example": page}, {})
            self.assertEqual(row["inputs"], [{"key": key, "amount": 1}])
            self.assertEqual(row["outputs"], row["inputs"])

    def test_coolant_routes_conserve_volume_and_reserve_fridge_accelerant(self):
        producers = collections.defaultdict(list)
        for row in read("recipes"):
            if row["map"] == "vacuumFreezerRecipes":
                # The endothermic fridge draws cryotheum independently from the same input hatches.
                for slot in row["inputs"]:
                    if slot.get("fluid"):
                        self.assertTrue({"cryotheum", "hydrogen"}.isdisjoint(
                            [slot["key"], *slot.get("alternatives", [])]), row["id"])
            for slot in row["outputs"]:
                producers[slot["key"]].append(row)

        raw = "dustCryotheum"
        cold = "msr_subcooled_cryotheum_dust"
        pre = "msr_prepressurized_liquid_hydrogen"
        circuit = {"key": "gregtech:gt.integrated_circuit", "amount": 0, "meta": 1}
        self.assertIn(cold, {p["key"] for p in read("materials")["powders"] if not p.get("legacy")})

        def portion(key, litres):
            if key in (raw, cold):
                # GT5U RecipesGregTech.fluidExtractorRecipes yields 250 L per native dust.
                self.assertEqual(litres % 250, 0)
                return {"key": key, "amount": litres // 250}
            return {"key": key, "amount": litres, "fluid": True}

        for source, target, litres, machine, ticks, eut, tools in (
                ("cryotheum", raw, 250, "fluidSolidifierRecipes", 60, 480, [circuit]),
                (raw, cold, 10000, "vacuumFreezerRecipes", 200, 30720, []),
                (cold, "msr_subcooled_cryotheum", 250, "fluidExtractionRecipes", 200, 240, []),
                ("fluid.liquidhydrogen", pre, 10000, "autoclaveRecipes", 40, 122880, [circuit]),
                (pre, "msr_high_pressure_liquid_hydrogen", 10000, "vacuumFreezerRecipes", 60, 122880, [])):
            with self.subTest(product=target):
                self.assertEqual(len(producers[target]), 1)
                row, = producers[target]
                self.assertFalse(row.get("legacy"))
                self.assertEqual((row["map"], row["ticks"], row["eut"]), (machine, ticks, eut))
                self.assertCountEqual(row["inputs"], [*tools, portion(source, litres)])
                self.assertEqual(row["outputs"], [portion(target, litres)])

    def test_reactor_coolants_never_exceed_return_temperature(self):
        fluids = {s["key"]: s for s in read("materials")["fluids"]}
        cooling = {c["cold"]: c for c in read("reactor")["cooling"]}
        # GT5U 5.09.54.279 GTPPFluids and MaterialsInit. Super Coolant is already at the 1 K floor.
        for key, warm, temperature, native in (
                ("msr_subcooled_super_coolant", "supercoolant", 1, 1),
                ("msr_subcooled_cryotheum", "cryotheum", 4, 5),
                ("msr_high_pressure_liquid_hydrogen", "fluid.liquidhydrogen", 2, 14)):
            fluid = fluids[key]
            self.assertEqual(cooling[fluid["name"]]["warm"], warm)
            self.assertFalse(fluid["gas"])
            self.assertEqual(fluid["temperature"], temperature)
            self.assertTrue(0 < fluid["temperature"] <= max(1, native - 1))
        pre = fluids["msr_prepressurized_liquid_hydrogen"]
        self.assertFalse(pre["gas"])
        self.assertEqual(pre["temperature"], 14)

    def test_alloy_tool_specialties_by_production_voltage(self):
        # GTNH 2.9.3 TGregworks attack and limb speed references, then GT5 MaterialsInit
        # durability, quality and speed benchmarks roughly two tiers above each production tier.
        benchmarks = {
            1920: (15, 2.5, 10240, 7, 32),          # Titanium / HSSE
            7680: (28, 3.5, 40960, 11, 32),         # TungstenSteel / Duranium
            30720: (32, 4.5, 1435392, 6, 20),       # Palladium, NaquadahAlloy / Tritanium
            122880: (40, 7.5, 2621440, 17, 256),    # Neutronium, HSSS / Infinity
            491520: (48, 9.5, 10485760, 24, 320),   # Adamantium / SpaceTime
            1966080: (50, 11.5, 10485760, 25, 320), # Infinity, Ichorium / stellar matter
            7864320: (50, 11.5, 20971520, 28, 1),   # Infinity, Ichorium / Eternity
        }
        tiers = collections.defaultdict(list)
        sources = {slot["key"]: row["eut"] for row in read("recipes") for slot in row["outputs"]}
        for metal in read("materials")["metals"]:
            form = ".ingotHot" if metal["voltage"] else ".molten"
            tiers[sources[metal["key"] + form]].append(metal["tools"])
        self.assertEqual(tiers.keys(), benchmarks.keys())
        for eut, group in tiers.items():
            attack, flight, durability, quality, speed = benchmarks[eut]
            limb = max(group, key=lambda item: item["flight"])
            head = max(group, key=lambda item: item["attack"])
            self.assertGreaterEqual(limb["flight"], 5 * flight)
            self.assertLess(limb["draw"], head["draw"])
            self.assertGreater(head["attack"], limb["attack"])
            self.assertLess(head["fragility"], limb["fragility"])
            for tool in group:
                self.assertTrue(9 * attack <= tool["attack"] <= 11 * attack, eut)
                self.assertTrue(0 < tool["fragility"] <= 1 and tool["weight"] > 0)
                self.assertTrue(tool["draw"] >= 2 and tool["handle"] > 0)
                self.assertTrue(1 <= tool["reinforced"] <= 3 and abs(tool["stonebound"]) <= 1)
                self.assertGreater(tool["durability"], durability)
                self.assertGreaterEqual(tool["quality"], quality)
                self.assertGreater(tool["speed"], speed)

    def test_native_alloy_recipe_times_and_loose_flow_fit_an_int(self):
        # TGregRecipeRegistry prices the largest extrusions at 16 half-ingots. GT's huge
        # rotor has 4x speed, 7.5 base damage and up to 2.5x overflow intake.
        tools = [metal["tools"] for metal in read("materials")["metals"]]
        for tool in tools:
            self.assertLess(80 + tool["durability"] * 16, 2**31)
            efficiency = 0.5 + (0.5 + 7.5 + tool["quality"]) * 0.1
            flow = 4 * tool["speed"] * 50
            for fuel in ("steam", "gas", "plasma"):
                self.assertGreater(tool[fuel], 0)
            loose = 3 * flow * tool["steam"] * 1.1 ** ((efficiency - 0.8) * 20)
            self.assertLess(loose * 2.5, 2**31)
            self.assertLess(loose * efficiency * 0.5, 2**31)
        for core, tip in itertools.product(tools, repeat=2):
            self.assertLess(80 + 2 * (core["durability"] + tip["durability"]), 2**31)

    def test_single_alloy_routes(self):
        # Group by product rather than naming conventions: catches stellar and chemical bypasses.
        rows = read("recipes")
        metals = {m["key"] for m in read("materials")["metals"]}
        products = collections.defaultdict(list)
        for row in rows:
            for slot in row["outputs"]:
                name, _, form = slot["key"].partition(".")
                if name in metals and form in ("dust", "molten"):
                    products[name].append(row)
        self.assertEqual(set(products), metals)
        for name, paths in products.items():
            self.assertEqual(len(paths), 1, name)
        bronze = products["bronze"][0]
        self.assertEqual(bronze["map"], "alloyBlastSmelterRecipes")
        self.assertEqual(bronze["outputs"], [{"key": "bronze.molten", "amount": 4608, "fluid": True}])
        self.assertIn({"key": "nuclide_f18", "amount": 250, "fluid": True}, bronze["inputs"])
        self.assertIn("nuclide_cu64", {x["key"] for x in bronze["inputs"]})
        self.assertIn({"key": "gregtech:gt.metaitem.01", "meta": 2035, "amount": 22}, bronze["inputs"])
        available = {x["key"] for row in rows if not row.get("legacy") for x in row["outputs"]}
        for row in rows:
            if row["id"].startswith("gtsr:metals/"):
                for slot in row["inputs"]:
                    if slot["key"].startswith(("nuclide_", "msr_", "molten_master_")):
                        self.assertIn(slot["key"], available, row["id"])
        for name in ("durne", "naqar", "trik", "naquex", "neutrix", "oganex"):
            fusion = products[name][0]
            self.assertEqual(fusion["map"], "fusionRecipes")
            self.assertEqual(len(fusion["inputs"]), 2)
            key = "molten_master_" + name
            master, = (r for r in rows if any(x["key"] == key for x in r["outputs"]))
            self.assertEqual(master["map"], "alloyBlastSmelterRecipes")
            self.assertIn(master["outputs"][0], fusion["inputs"])
            self.assertEqual(master["outputs"][0]["amount"], fusion["outputs"][0]["amount"])
            self.assertGreaterEqual(sum(x["key"].startswith("nuclide_") for x in master["inputs"]), 2)
        for row in rows:
            if row["id"].startswith("gtsr:isotope/return-"):
                self.assertLess(row["outputs"][0]["chance"], 10000)

    def test_six_isotope_anchor_has_one_production_path(self):
        recipes = read("recipes")

        def producer(key, machine, count):
            row, = [r for r in recipes if any(s["key"] == key for s in r["outputs"])]
            self.assertEqual((row["map"], row["outputs"][0]["amount"]), (machine, count))
            return {s["key"]: s["amount"] for s in row["inputs"] if s["amount"]}

        self.assertEqual(producer("nuclide_stellar_anchor", "autoclaveRecipes", 4),
                         {"anchor_nuclei": 6, "ic2distilledwater": 4000})
        self.assertEqual(producer("anchor_nuclei", "mixerRecipes", 6), {"anchor_ag_mix": 3, "anchor_ta_mix": 3})
        for name, atoms in (("ag", ["ag110m", "cd115m", "in115m"]), ("ta", ["ta180m", "ir192m2", "ho166m"])):
            self.assertEqual(producer("anchor_" + name + "_mix", "mixerRecipes", 3),
                             {"nuclide_" + a + "_crit": 1 for a in atoms})

    def test_late_material_gates_and_totals(self):
        recipes = {r["id"]: r for r in read("recipes")}
        late = {k.split("/")[1]: r for k, r in recipes.items() if k.startswith("gtsr:late/")}
        self.assertEqual(len(late), 48)
        for r in late.values():
            self.assertLessEqual(sum(not s.get("fluid") for s in r["inputs"]), 9)
            self.assertFalse(any(s.get("chance", 10000) != 10000 for s in r["outputs"]))
        for code, cost, power, seconds in [
                ("astral", 8, 7864320, 1), ("celestial", 6, 31457280, 1), ("chromatic", 65, 7864320, 1)]:
            mix, beam, laser = (late[code + "-" + stage] for stage in ("blend", "irradiate", "laser"))
            self.assertEqual(sum(s["amount"] for s in mix["inputs"]), cost)
            self.assertEqual(mix["outputs"][0]["amount"], 64 if code == "chromatic" else 1)
            self.assertEqual([dict(mix["outputs"][0], amount=1)], beam["inputs"])
            self.assertEqual(beam["outputs"], laser["inputs"][:1])
            self.assertEqual(laser["inputs"][1], {"key": "miscutils:MU-metaitem.01", "meta": 32105, "amount": 0})
            self.assertEqual((laser["eut"], laser["ticks"], laser["outputs"][0]["amount"]), (power, seconds * 20, 1))
        for code in ("tairitsu", "shijima", "churitsu"):
            row = late[code]
            self.assertEqual(sum(s["amount"] for s in row["inputs"]), 27)
            self.assertEqual(row["outputs"][0]["amount"], 27)
        for code, startup, cost, duration in [
                ("duranium", 140, (16, 125), 64), ("tritanium", 200, (48, 32), 64),
                ("neutronium", 600, (144, 144), 240)]:
            prep, fusion = late[code + "-prime"], late[code]
            self.assertEqual(fusion["fusion_threshold"], startup * 1000000)
            self.assertEqual(tuple(s["amount"] for s in fusion["inputs"]), cost)
            self.assertEqual(fusion["ticks"] * 4, duration)
            self.assertEqual(prep["inputs"][1]["amount"], prep["outputs"][0]["amount"])
            self.assertEqual(prep["outputs"][0]["amount"] * fusion["outputs"][0]["amount"], 144 * cost[0])
        self.assertEqual(late["living-solder"]["chemplant_casing_tier"], 7)
        for name, inputs, output in (("indalloy", [12, 5, 1, 2, 1, 1, 1, 2, 0], 14400),
                                     ("biocells", [16, 1, 1, 0], 1),
                                     ("living-solder", [0, 1, 2, 1, 4500, 4500, 1000], 40320)):
            self.assertEqual([s["amount"] for s in late[name]["inputs"]], inputs)
            self.assertEqual(late[name]["outputs"][0]["amount"], output)
        variants = {"carbon": (1, 64), "silver": (2, 1), "neutronium": (1, 1), "glowstone": (2, 64),
                    "gold": (3, 1), "transcendent": (2, 1), "sixphase": (3, 8), "white_dwarf": (3, 4),
                    "black_dwarf": (3, 4), "universium": (3, 2), "eternity": (3, 1), "magmatter": (4, 1)}
        for code, (tier, base) in variants.items():
            seed, forge = late[code + "-seed"], late[code + "-nanites"]
            self.assertEqual(forge["nano_forge_tier"], tier)
            self.assertEqual(seed["outputs"], [{"key": code + "_nanite_seed", "amount": 8}])
            self.assertIn(seed["outputs"][0], forge["inputs"])
            self.assertGreaterEqual(sum(s["amount"] > 0 for s in seed["inputs"]), 3)
            stacks = {1: [9], 2: [14], 4: [20], 8: [32], 64: [64, 64]}
            self.assertEqual([s["amount"] for s in forge["outputs"]], stacks[base], code)
            self.assertTrue(all(s["amount"] <= 64 and s["meta"] == forge["outputs"][0]["meta"]
                                for s in forge["outputs"]))
        self.assertEqual(late["magmatter-nanites"]["inputs"][5], {"key": "circuitMAX", "amount": 1})
        for powder in read("materials")["powders"]:
            if powder["key"].endswith("_nanite_seed"):
                self.assertNotIn("seed", powder["name"].lower())
                self.assertEqual(powder["radiation"], 1, powder["key"])
            if powder["key"].endswith("target"):
                self.assertTrue(powder["formula"], powder["key"])
        for code, uu, seconds in [("silver", 200000, 750), ("gold", 300000, 1000)]:
            row = late[code + "-nanites"]
            self.assertEqual([s["amount"] for s in row["inputs"]], [0, 8, 16, 8, uu])
            self.assertEqual(row["ticks"], seconds * 20)
        for stage in ("blend", "irradiate", "laser"):
            for code in ("astral", "celestial", "chromatic"):
                self.assertTrue(late[code + "-" + stage]["reaction"]["formula"])
        self.assertEqual(recipes["gtsr:proton/r6-chain-tr-meta"]["reaction"]["type"], "辐射质子俘获")
        self.assertEqual(recipes["gtsr:ev-salt/tib-isotope-finish"]["outputs"][-1],
                         {"key": "molten.metastable oganesson", "amount": 36, "fluid": True})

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
                         dict(fluids=349, powders=264, decays=142, metals=18))
        specs = list(itertools.chain.from_iterable(data.values()))
        for field in ("key", "name"):
            self.assertEqual(len(specs), len({s[field].lower() for s in specs}))
        self.assertEqual({s["id"] for s in data["metals"]}, set(range(22000, 22018)))
        self.assertEqual(sum(len(s["forms"]) for s in data["metals"]), 114)
        self.assertEqual(sum(bool(s["radiation"]) for s in data["fluids"]), 120)
        bound = {s["key"] for s in data["powders"]}
        for spec in data["decays"]:
            if ":" not in spec["target"]:
                self.assertIn(spec["target"], bound, spec)
            self.assertTrue(0 < 320 * spec["seconds"] <= 2**31 - 1)
            bound.add(spec["key"])

    def test_native_and_custom_maps(self):
        rows = read("recipes")
        self.assertEqual(sum(not r.get("legacy") for r in rows), 1187)
        self.assertEqual(sum(bool(r.get("legacy")) for r in rows), 7)
        self.assertEqual(len({r["id"] for r in rows}), len(rows))
        self.assertEqual({r["id"] for r in rows if r["map"] == "assemblerRecipes"}, {
            "gtsr:isotope/device-box", "gtsr:isotope/device-decay-warehouse",
            "gtsr:assembler/r6-synth-critical-singularity",
            "gtsr:late/biocells", *("gtsr:late/" + code + "-seed" for code in
                                    ("carbon", "silver", "neutronium", "glowstone", "gold", "transcendent",
                                     "sixphase", "white_dwarf", "black_dwarf", "universium", "eternity", "magmatter"))})
        self.assertEqual([(a["id"], a["amount"], a["ticks"]) for a in read("reactor")["assembly"]],
                         [("shield", 16, 400), ("constraint", 8, 600), ("crown_casting", 16, 400)])
        counts = collections.Counter(r["map"] for r in rows)
        self.assertEqual([counts[k] for k in ("reactor", "stellar", "activation", "proton", "fusionRecipes", "decay")],
                         [24, 61, 215, 65, 85, 145])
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
            if r["id"] == "gtsr:proton/r6-crit-am242m-og":
                self.assertEqual(r["inputs"], [{"key": "nuclide_am242m", "amount": 1},
                                               {"key": "gregtech:gt.metaitem.01", "amount": 1, "meta": 2029}])
                self.assertEqual(r["outputs"], [{"key": "molten.metastable oganesson", "amount": 144, "fluid": True}])
            elif len(r["outputs"]) == 1:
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
        self.assertEqual(chances, {(False, True): 54, (True, True): 12, (True, False): 27, (False, False): 142})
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

    def test_oxygen_feed_requires_a_circuit_to_avoid_fungal_recipe_overlap(self):
        feed = next(r for r in read("recipes") if r["id"] == "gtsr:isotope/supply-feed-o2")
        self.assertEqual([p for p in feed["inputs"] if not p.get("fluid")],
                         [{"key": "gregtech:gt.integrated_circuit", "amount": 0, "meta": 24}])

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
        feeds = collections.defaultdict(set)
        for r in recipes:
            if r["map"] == "stellar":
                self.assertTrue(r["reaction"]["type"] and r["reaction"]["formula"], r["id"])
                self.assertEqual(r["ticks"], 400, r["id"])
                self.assertEqual(r["eut"], 0, r["id"])
                self.assertNotIn("mode", r)
                feed = r["inputs"][0]
                selector = r["inputs"][1]["meta"] if len(r["inputs"]) == 2 else None
                options = feeds[feed["key"], feed.get("meta", 0)]
                self.assertNotIn(selector, options)
                options.add(selector)
                if len(options) > 1:
                    self.assertNotIn(None, options)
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
