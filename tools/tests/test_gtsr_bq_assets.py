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
        cls.line = json.loads((cls.source / cls.index_path).read_bytes())["questLines"][0]
        cls.paths = {}
        for entry in cls.line["entries"]:
            path = cls.source / entry["questFile"]
            cls.paths[json.loads(path.read_bytes())["questIDLow:4"]] = path

    def quest(self, seq):
        return json.loads(self.paths[seq].read_bytes())

    def test_native_roundtrip_preserves_all_resources_and_locale_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            ws = self.workspace(Path(tmp))
            saved = ws.import_package("steam", self.source, "gtsr")
            self.assertFalse(saved["issues"])
            ws.export("steam", Path(tmp) / "copy", saved["revision"])
            self.verifier["verify"](self.source, Path(tmp) / "copy", "gtsr")

    def test_all_chapters_have_native_rewards_and_nonconsuming_targets(self):
        lines = json.loads((self.source / self.index_path).read_bytes())["questLines"]
        self.assertEqual([(1, 106), (2, 225), (3, 96)],
                         [(line["idLow"], len(line["entries"])) for line in lines])
        coins = {"dreamcraft:CoinChemist" + suffix for suffix in ("", "I", "II", "III", "IV")}
        recipes = json.loads((self.source / "assets/gtsr/isotope/recipes.json").read_bytes())
        nanites = {(r["outputs"][0]["key"], r["outputs"][0]["meta"]): r["outputs"]
                   for r in recipes if r["map"] == "nanoForgeRecipes"}
        self.assertEqual(len(nanites), 12)
        used = set()
        for line in lines:
            for entry in line["entries"]:
                quest = json.loads((self.source / entry["questFile"]).read_bytes())
                seq = quest["questIDLow:4"]
                self.assertNotIn(seq, used)
                used.add(seq)
                rewards = quest["rewards:9"]
                self.assertEqual(list(range(len(rewards))), sorted(r["index:3"] for r in rewards.values()))
                stacks = [s for r in rewards.values() for s in r.get("rewards:9", {}).values()]
                paid = [s for s in stacks if s["id:8"] in coins]
                self.assertEqual(1, len(paid), seq)
                self.assertGreater(paid[0]["Count:3"], 0)
                self.assertTrue(len(stacks) > 1 or seq == 79, seq)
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
        lines = json.loads((self.source / self.index_path).read_bytes())["questLines"]
        line = next(row for row in lines if row["idLow"] == 2)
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
        self.assertEqual(set(range(1, 109)) - {66, 105}, set(self.paths))
        self.assertEqual(adapter.LINE_HIGH, self.line["idHigh"])
        self.assertEqual(1, self.line["idLow"])
        self.assertEqual(900, self.line["orderIndex"])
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
        self.assertEqual("bq_standard:checkbox", self.quest(83)["tasks:9"]["0:10"]["taskID:8"])
        abyssal = self.quest(84)["tasks:9"]["0:10"]
        self.assertEqual("bq_standard:retrieval", abyssal["taskID:8"])
        self.assertEqual((0, 1), (abyssal["consume:1"], abyssal["ignoreNBT:1"]))
        bucket = abyssal["requiredItems:9"]["0:10"]
        self.assertEqual(("gtsr:AbyssalObsessionBucket", 1), (bucket["id:8"], bucket["Count:3"]))
        self.assertEqual([70], [p["questIDLow:4"] for p in self.quest(84)["preRequisites:9"].values()])
        for seq, prereq in ((83, 40), (68, 83), (77, 83), (67, 33)):
            self.assertIn(prereq, [p["questIDLow:4"] for p in self.quest(seq)["preRequisites:9"].values()])
        foundry = self.quest(68)
        self.assertEqual("OR", foundry["properties:10"]["betterquesting:10"]["taskLogic:8"])
        routes = list(foundry["tasks:9"].values())
        self.assertEqual(["bq_standard:retrieval"] * 2, [t["taskID:8"] for t in routes])
        self.assertEqual([("gregtech:gt.blockmachines", 14917), ("gtsr:SpacetimeAnchorBeacon", 0)],
                         [(s["id:8"], s["Damage:2"]) for t in routes for s in t["requiredItems:9"].values()])
        critical = self.quest(85)
        self.assertEqual([64, 83], [p["questIDLow:4"] for p in critical["preRequisites:9"].values()])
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
        task = self.quest(51)["tasks:9"]["0:10"]
        self.assertEqual(0, task["consume:1"])
        self.assertEqual([("gtsr:ore_integration_module", 0), ("gtsr:ore_integration_module", 48)],
                         [(item["id:8"], item["Damage:2"]) for item in task["requiredItems:9"].values()])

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
