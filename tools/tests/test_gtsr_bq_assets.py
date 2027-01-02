"""Exercise the shipped native BQ assets with the current MiaoBQIT workbench."""

import json
import os
from pathlib import Path
import runpy
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import gtsr_bq_assets as adapter


class ReviewedPackTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        editor = Path(os.environ.get("GTSR_BQIT_ROOT", adapter.REPO_ROOT.parent / "ToolGT-MiaoBQIT"))
        cls.verifier = runpy.run_path(str(editor / "tools/verify-bq-roundtrip.py"))
        sys.path.insert(0, str(editor))
        try:
            from bq_workspace import BqWorkspaces
        finally:
            sys.path.pop(0)
        cls.workspace = BqWorkspaces
        cls.source = adapter.REPO_ROOT / "src/main/resources"
        cls.index_path = "assets/gtsr/bqquests/index.json"
        cls.lines = json.loads((cls.source / cls.index_path).read_bytes())["questLines"]
        cls.paths = {}
        cls.chapters = {}
        for line in cls.lines:
            ids = cls.chapters[line["idLow"]] = set()
            for entry in line["entries"]:
                path = cls.source / entry["questFile"]
                seq = json.loads(path.read_bytes())["questIDLow:4"]
                ids.add(seq)
                cls.paths[seq] = path

    def quest(self, seq):
        return json.loads(self.paths[seq].read_bytes())

    def single_target(self, seq):
        task, = self.quest(seq)["tasks:9"].values()
        self.assertEqual("bq_standard:retrieval", task["taskID:8"], seq)
        stack, = task["requiredItems:9"].values()
        return stack["id:8"], stack["Damage:2"], stack["Count:3"]

    def test_native_roundtrip_preserves_all_resources_and_locale_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            ws = self.workspace(Path(tmp))
            saved = ws.import_package("steam", self.source, "gtsr")
            self.assertFalse(saved["issues"])
            ws.export("steam", Path(tmp) / "copy", saved["revision"])
            self.verifier["verify"](self.source, Path(tmp) / "copy", "gtsr")

    def test_all_chapters_have_native_rewards_and_nonconsuming_targets(self):
        self.assertEqual([(1, 900, 110), (4, 901, 40), (3, 902, 96), (2, 903, 225)],
                         [(line["idLow"], line["orderIndex"], len(line["entries"])) for line in self.lines])
        self.assertEqual({adapter.LINE_HIGH}, {line["idHigh"] for line in self.lines})
        guides = {1, 6, 22, 24, 39, 40, 83, 115, 706, 732, 733, 736}
        unpaid = guides | {710, 721, 723, 725, 727, 738}
        no_coins = unpaid | {735, 739, 753, 757, 758, 759}
        coins = {"dreamcraft:CoinChemist" + suffix for suffix in ("", "I", "II", "III", "IV")}
        recipes = json.loads((self.source / "assets/gtsr/isotope/recipes.json").read_bytes())
        nanites = {(r["outputs"][0]["key"], r["outputs"][0]["meta"]): r["outputs"]
                   for r in recipes if r["map"] == "nanoForgeRecipes"}
        self.assertEqual(len(nanites), 12)
        used = set()
        for line in self.lines:
            for entry in line["entries"]:
                quest = json.loads((self.source / entry["questFile"]).read_bytes())
                seq = quest["questIDLow:4"]
                self.assertNotIn(seq, used)
                used.add(seq)
                tasks = quest["tasks:9"]
                self.assertTrue(tasks, seq)
                for task in tasks.values():
                    kind = task["taskID:8"]
                    self.assertEqual(seq in guides or seq == 69, kind == "bq_standard:checkbox", seq)
                    self.assertNotEqual("bq_standard:fluid", kind, seq)
                    self.assertNotIn("requiredFluids:9", task, seq)
                    if kind == "bq_standard:retrieval":
                        self.assertEqual((0, 0), (task["consume:1"], task["autoConsume:1"]), seq)
                        self.assertTrue(task["requiredItems:9"], seq)
                rewards = quest["rewards:9"]
                self.assertEqual(seq not in unpaid, bool(rewards), seq)
                self.assertEqual(list(range(len(rewards))), sorted(r["index:3"] for r in rewards.values()))
                fixed = [s for r in rewards.values() for s in r.get("rewards:9", {}).values()]
                choices = [s for r in rewards.values() for s in r.get("choices:9", {}).values()]
                self.assertFalse(any(s["id:8"] in coins for s in choices), seq)
                self.assertEqual(0 if seq in no_coins else 1, sum(s["id:8"] in coins for s in fixed), seq)
                stacks = fixed + choices
                if rewards and seq not in (753, 757, 758):
                    self.assertGreater(len(stacks), 1, seq)
                self.assertTrue(all(1 <= s["Count:3"] <= 64 for s in stacks), seq)
                if 614 <= seq <= 625:
                    target = quest["tasks:9"]["0:10"]["requiredItems:9"]["0:10"]
                    batch = nanites.pop((target["id:8"], target["Damage:2"]))
                    self.assertEqual(sum(s["amount"] for s in batch), target["Count:3"], seq)
                    same = [s for s in stacks if (s["id:8"], s["Damage:2"]) == (target["id:8"], target["Damage:2"])]
                    self.assertEqual(sum(s["Count:3"] for s in same), target["Count:3"], seq)
                if seq == 528:
                    self.assertEqual({472, 527}, {p["questIDLow:4"] for p in quest["preRequisites:9"].values()})
                    self.assertEqual("AND", quest["properties:10"]["betterquesting:10"]["questLogic:8"])
                for s in stacks:
                    if s["id:8"] == "IC2:itemFluidCell":
                        if seq in (70, 112):
                            self.assertNotIn("tag:10", s)
                            continue
                        fluid = s["tag:10"]["Fluid:10"]
                        self.assertEqual(1000, fluid["Amount:3"])
                        self.assertTrue(fluid["FluidName:8"])
                if 353 <= seq <= 398 or 601 <= seq <= 625:
                    task = quest["tasks:9"]["0:10"]
                    self.assertEqual("bq_standard:retrieval", task["taskID:8"])
                    self.assertEqual((0, 0), (task["consume:1"], task["ignoreNBT:1"]))
        self.assertFalse(nanites)

    def test_isotope_chapter_is_connected_without_cross_chapter_links(self):
        # BQ only draws arrows between tasks visible on the same page.
        line = next(row for row in self.lines if row["idLow"] == 2)
        positions, parents = {}, {}
        for entry in line["entries"]:
            box = json.loads((self.source / entry["entryFile"]).read_bytes())
            quest = json.loads((self.source / entry["questFile"]).read_bytes())
            seq = quest["questIDLow:4"]
            positions[seq] = tuple(box[axis + ":3"] + box["size" + axis.upper() + ":3"] / 2
                                   for axis in ("x", "y"))
            parents[seq] = {p["questIDLow:4"] for p in quest["preRequisites:9"].values()
                            if p["questIDHigh:4"] == line["idHigh"]}
        self.assertEqual(len(positions), len(set(positions.values())))
        neighbours = {seq: set() for seq in positions}
        for seq, required in parents.items():
            for parent in required & positions.keys():
                neighbours[seq].add(parent)
                neighbours[parent].add(seq)
                self.assertEqual(62, max(abs(a - b) for a, b in zip(positions[seq], positions[parent])),
                                 (parent, seq))
        reached, pending = set(), [401]
        while pending:
            seq = pending.pop()
            if seq not in reached:
                reached.add(seq)
                pending.extend(neighbours[seq] - reached)
        self.assertEqual(set(positions), reached)
        for seq in range(614, 626):
            self.assertTrue(parents[seq] & positions.keys(), seq)

    def test_reviewed_edges(self):
        self.assertEqual((set(range(1, 109)) - {66, 105}) | {112, 113, 114, 115}, self.chapters[1])
        gate = self.quest(22)
        self.assertEqual("OR", gate["properties:10"]["betterquesting:10"]["questLogic:8"])
        self.assertEqual({14, 15, 21}, {p["questIDLow:4"] for p in gate["preRequisites:9"].values()})
        for seq, parent in ((61, 40), (50, 61)):
            self.assertEqual([(adapter.LINE_HIGH, parent)], [
                (p["questIDHigh:4"], p["questIDLow:4"]) for p in self.quest(seq)["preRequisites:9"].values()
            ])
        self.assertEqual(("gregtech:gt.blockmachines", 14977, 1), self.single_target(37))
        for seq in (42, 102):
            self.assertEqual(("gtsr:HubTerminal", 0, 1), self.single_target(seq))
        self.assertEqual(("gregtech:gt.blockmachines", 14917, 1), self.single_target(112))
        self.assertEqual(("gtsr:PortableContainment", 0, 1), self.single_target(113))
        self.assertEqual(("gtsr:ContainmentAmmo", 0, 1), self.single_target(114))
        cell_ores = []
        for seq in range(71, 77):
            task = self.quest(seq)["tasks:9"]["0:10"]
            stack = task["requiredItems:9"]["0:10"]
            self.assertEqual(0, task["consume:1"])
            self.assertEqual(0, task["ignoreNBT:1"])
            self.assertEqual(1, task["partialMatch:1"])
            self.assertEqual(("gregtech:gt.metaitem.01", 0, 1),
                             (stack["id:8"], stack["Damage:2"], stack["Count:3"]))
            self.assertNotIn("tag:10", stack)
            cell_ores.append(stack["OreDict:8"])
        self.assertEqual({"cellwastesigh", "cellthickgrease", "cellmetalgrit", "cellumbralmire",
                          "cellsanzu_residual_steam", "cellwithered_breath"}, set(cell_ores))
        location = self.quest(70)["tasks:9"]["0:10"]
        self.assertEqual("bq_standard:location", location["taskID:8"])
        self.assertEqual(("prosperity", 78, -1),
                         (location["gtsrDimension:8"], location["dimension:3"], location["range:3"]))
        reward = self.quest(79)["rewards:9"]
        self.assertEqual(2, len(reward))
        self.assertEqual("bq_standard:choice", reward["0:10"]["rewardID:8"])
        choices = reward["0:10"]["choices:9"]
        self.assertEqual({"gtsr:MimicAmmo762Pack", "gtsr:MimicAmmo20Pack", "gtsr:MimicAmmo35Pack"},
                         {s["id:8"] for s in choices.values()})
        self.assertTrue(all(s["Count:3"] == 1 for s in choices.values()))
        mimic, = self.quest(79)["tasks:9"].values()
        self.assertEqual(1, mimic["requireOnlyOneItem:1"])
        self.assertEqual(choices, mimic["requiredItems:9"])
        self.assertEqual("bq_standard:checkbox", self.quest(83)["tasks:9"]["0:10"]["taskID:8"])
        abyssal = self.quest(84)["tasks:9"]["0:10"]
        self.assertEqual("bq_standard:retrieval", abyssal["taskID:8"])
        self.assertEqual((0, 1), (abyssal["consume:1"], abyssal["ignoreNBT:1"]))
        bucket = abyssal["requiredItems:9"]["0:10"]
        self.assertEqual(("gtsr:AbyssalObsessionBucket", 1), (bucket["id:8"], bucket["Count:3"]))
        self.assertEqual([70], [p["questIDLow:4"] for p in self.quest(84)["preRequisites:9"].values()])
        for seq, prereq in ((83, 40), (68, 83), (77, 83), (67, 33),
                            (112, 69), (113, 82), (114, 113), (115, 81)):
            self.assertIn(prereq, [p["questIDLow:4"] for p in self.quest(seq)["preRequisites:9"].values()])
        foundry = self.quest(68)
        self.assertEqual("OR", foundry["properties:10"]["betterquesting:10"]["taskLogic:8"])
        routes = list(foundry["tasks:9"].values())
        self.assertEqual(["bq_standard:retrieval"] * 2, [t["taskID:8"] for t in routes])
        self.assertEqual([("gregtech:gt.blockmachines", 14917), ("gtsr:SpacetimeAnchorBeacon", 0)],
                         [(s["id:8"], s["Damage:2"]) for t in routes for s in t["requiredItems:9"].values()])
        critical = self.quest(85)
        self.assertEqual([64], [p["questIDLow:4"] for p in critical["preRequisites:9"].values()])
        self.assertNotIn("UHV", critical["properties:10"]["betterquesting:10"]["name:8"])
        bronze = self.quest(100)
        bronze_task = bronze["tasks:9"]["0:10"]
        bronze_stack = bronze_task["requiredItems:9"]["0:10"]
        self.assertEqual(("gregtech:gt.blockmachines", 14865, 1, 0),
                         (bronze_stack["id:8"], bronze_stack["Damage:2"],
                          bronze_stack["Count:3"], bronze_task["consume:1"]))
        self.assertEqual([3], [p["questIDLow:4"] for p in bronze["preRequisites:9"].values()])
        bronze_reward = bronze["rewards:9"]["0:10"]["rewards:9"]["0:10"]
        self.assertEqual(("gregtech:gt.blockframes", 300, 2),
                         (bronze_reward["id:8"], bronze_reward["Damage:2"], bronze_reward["Count:3"]))

    def test_crushing_is_an_active_prerequisite_of_washing(self):
        for target, source in ((51, 101), (62, 51)):
            self.assertEqual([source], [p["questIDLow:4"] for p in self.quest(target)["preRequisites:9"].values()])
            modules = self.quest(target)["rewards:9"]["0:10"]["rewards:9"].values()
            self.assertEqual([(48, 1)], [(s["Damage:2"], s["Count:3"]) for s in modules
                                         if s["id:8"] == "gtsr:ore_integration_module"])
        task = self.quest(51)["tasks:9"]["0:10"]
        self.assertEqual(0, task["consume:1"])
        self.assertEqual([("gtsr:ore_integration_module", 0), ("gtsr:ore_integration_module", 48)],
                         [(item["id:8"], item["Damage:2"]) for item in task["requiredItems:9"].values()])

    def test_replaced_retrievals_do_not_reuse_saved_progress_slots(self):
        # BetterQuesting restores partial progress by task type and index, not by target stack.
        for seq in (21, 27, 29, 37, 45, 46, 51, 58, 59, 62, 64, 65):
            # Quest 37 previously used slots 0 and 1 for different machines.
            expected = [("bq_standard:retrieval", 2 if seq == 37 else 1)]
            if seq == 58:
                expected.append(("bq_standard:retrieval", 2))
            tasks = self.quest(seq)["tasks:9"]
            self.assertEqual(expected, [(t["taskID:8"], t["index:3"]) for t in tasks.values()], seq)

    def test_luv_casings_require_the_controller_then_its_product(self):
        casings = [(n, stack["Count:3"]) for n in self.paths for reward in self.quest(n)["rewards:9"].values()
                   for stack in reward.get("rewards:9", reward.get("choices:9", {})).values()
                   if (stack["id:8"], stack["Damage:2"]) == ("gregtech:gt.blockcasings8", 6)]
        self.assertCountEqual([(63, 32), (64, 32)], casings)
        for seq, follow_up, meta in ((55, 63, 14915), (56, 64, 14914)):
            self.assertEqual(("gregtech:gt.blockmachines", meta, 1), self.single_target(seq))
            parent, = self.quest(follow_up)["preRequisites:9"].values()
            self.assertEqual((adapter.LINE_HIGH, seq), (parent["questIDHigh:4"], parent["questIDLow:4"]))
        self.assertEqual(("gtsr:CriticalSteamEntangledSingularity", 0, 1), self.single_target(64))

    def test_cell_targets_preserve_legacy_fluid_order_volume_and_progress_slots(self):
        dense = ["densesteam", "densesuperheatedsteam", "densesupercriticalsteam"]
        targets = {
            13: ["ic2distilledwater"], 14: ["ic2superheatedsteam"], 28: ["air"], 30: ["lava"],
            32: ["ic2superheatedsteam", "air"], 58: ["ic2superheatedsteam"], 63: dense,
            96: ["combustionpromotor"], 98: ["plasma.helium"], 402: ["ic2distilledwater"],
            403: ["gtsr_industrial_dry_hydrogen"], 404: ["gtsr_industrial_msr_lif_nakf_blend"],
            428: ["steam", "ic2superheatedsteam", "supercriticalsteam"] + dense,
            477: ["supercoolant", "cryotheum", "temporalfluid"],
        }
        for seq, names in targets.items():
            quest = self.quest(seq)
            alternatives = seq in (63, 428, 477)
            self.assertEqual("OR" if alternatives else "AND",
                             quest["properties:10"]["betterquesting:10"]["taskLogic:8"], seq)
            tasks = list(quest["tasks:9"].values())
            if seq == 58:
                self.assertEqual("gtsr:SteamEntangledSingularity",
                                 tasks.pop(0)["requiredItems:9"]["0:10"]["id:8"])
            expected = [[name] for name in names] if alternatives else [names]
            self.assertEqual(len(expected), len(tasks), seq)
            for index, (task, group) in enumerate(zip(tasks, expected), start=2 if seq == 58 else 0):
                self.assertEqual(("bq_standard:retrieval", index, 0, 1, 0),
                                 (task["taskID:8"], task["index:3"], task["ignoreNBT:1"],
                                  task["partialMatch:1"], task["requireOnlyOneItem:1"]), seq)
                items = task["requiredItems:9"]
                self.assertEqual(len(group), len(items), seq)
                for i, name in enumerate(group):
                    self.assertEqual({"id:8": "IC2:itemFluidCell", "Damage:2": 0, "OreDict:8": "",
                                      "Count:3": 4 if seq == 30 else 1,
                                      "tag:10": {"Fluid:10": {"Amount:3": 1000, "FluidName:8": name}}},
                                     items[f"{i}:10"], seq)

    def test_ruins_witnesses_and_spawners(self):
        self.assertEqual([70], [p["questIDLow:4"] for p in self.quest(702)["preRequisites:9"].values()])
        project = self.quest(710)
        self.assertEqual("AND", project["properties:10"]["betterquesting:10"]["questLogic:8"])
        self.assertEqual({722, 724, 726}, {p["questIDLow:4"] for p in project["preRequisites:9"].values()})
        for seq, witness in ((710, 731), (721, 722), (723, 724)):
            quest = self.quest(seq)
            self.assertEqual("OR", quest["properties:10"]["betterquesting:10"]["taskLogic:8"])
            interact, trophy = quest["tasks:9"].values()
            self.assertEqual("bq_standard:interact_item", interact["taskID:8"])
            self.assertTrue(interact["block:10"]["nbt:10"])
            self.assertEqual(self.quest(witness)["tasks:9"]["0:10"]["requiredItems:9"], trophy["requiredItems:9"])
        self.assertEqual(("gtsr:CausalFragment", 0, 1), self.single_target(734))
        self.assertEqual(("gtsr:CausalFragment", 0, 2), self.single_target(739))
        self.assertEqual(("gtsr:DimensionalHeterogeneousCore", 0, 1), self.single_target(737))
        ordinary = {f"gtsr.EchoDR{n:02}" for n in (1, 3, 4, 9, 11, 12, 14, 15, 17, 18, 20)}
        for seq, item, key in ((757, "itemSoulVessel", "id:8"), (758, "itemBrokenSpawner", "mobType:8"),
                               (759, "blockPoweredSpawner", "mobType:8")):
            task, = self.quest(seq)["tasks:9"].values()
            self.assertEqual((0, 1, 1), (task["ignoreNBT:1"], task["partialMatch:1"], task["requireOnlyOneItem:1"]))
            targets = task["requiredItems:9"].values()
            self.assertEqual({"EnderIO:" + item}, {s["id:8"] for s in targets})
            self.assertCountEqual(ordinary, [s["tag:10"][key] for s in targets])
        for seq, levels in ((753, 6), (757, 30), (758, 30)):
            rewards = self.quest(seq)["rewards:9"].values()
            self.assertEqual([(1, levels)], [(r["isLevels:1"], r["amount:3"]) for r in rewards
                                             if r["rewardID:8"] == "bq_standard:xp"])

    def candidate(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        files = self.verifier["load_source"](self.source, "gtsr")[0]
        for path, data in files.items():
            target = root / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
        return root

    def test_removing_crushing_quest_fails_before_install(self):
        root = self.candidate()
        index = root / self.index_path
        pack = json.loads(index.read_bytes())
        entries = pack["questLines"][0]["entries"]
        entries[:] = [e for e in entries if self.source / e["questFile"] != self.paths[51]]
        index.write_text(json.dumps(pack), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "missing prerequisite"):
            self.verifier["load_source"](root, "gtsr")

    def test_audit_rejects_index_duplicate_missing_and_dangling(self):
        root = self.candidate()
        index = root / self.index_path
        original = index.read_bytes()
        for mutation in ("duplicate", "missing", "dangling", "escape"):
            pack = json.loads(original)
            entries = pack["questLines"][0]["entries"]
            if mutation == "duplicate":
                entries.append(entries[0])
            elif mutation == "missing":
                entries[0]["questFile"] = "assets/gtsr/bqquests/Quests/missing.json"
            elif mutation == "dangling":
                entries[0]["entryFile"] = entries[1]["entryFile"]
            else:
                entries[0]["questFile"] = "assets/gtsr/bqquests/Quests/../outside.json"
            index.write_text(json.dumps(pack), encoding="utf-8")
            with self.subTest(mutation=mutation), self.assertRaises((ValueError, FileNotFoundError)):
                self.verifier["load_source"](root, "gtsr")

    def test_unexpected_file_cannot_overwrite_workbench_input(self):
        root = self.candidate()
        extra = root / "foreign.json"
        extra.write_bytes(b"{}")
        with self.assertRaisesRegex(ValueError, "paths differ"):
            self.verifier["verify"](self.source, root, "gtsr")
        self.assertEqual(b"{}", extra.read_bytes())

    def test_audit_detects_missing_and_wrong_fluid_nbt(self):
        source = self.candidate()
        export = self.candidate()
        relative = self.paths[71].relative_to(self.source)
        quest = self.quest(71)
        fluid = {"FluidName:8": "wastesigh", "Amount:3": 1000}
        quest["tasks:9"]["0:10"]["requiredItems:9"]["0:10"]["tag:10"] = {"Fluid:10": fluid}
        (source / relative).write_text(json.dumps(quest), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "bytes differ"):
            self.verifier["verify"](source, export, "gtsr")
        fluid["FluidName:8"] = "wrongfluid"
        (export / relative).write_text(json.dumps(quest), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "bytes differ"):
            self.verifier["verify"](source, export, "gtsr")

    def test_resolved_path_cannot_escape_owned_root(self):
        with self.assertRaises(ValueError):
            adapter.within(self.source.parent / "foreign", self.source)
