"""Only enter the standalone snapshot parser, never the TestLab host."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "tools/testlab/prosperity_pair.py"
METALS = json.loads((ROOT / "src/main/resources/assets/gtsr/isotope/materials.json").read_bytes())["metals"]
IDS = {metal["name"]: 500 + i for i, metal in enumerate(METALS)}


def cfg(mapping):
    entries = "".join(f'I:"{name}"={value}\n' for name, value in mapping.items())
    return "other {\nmaterial-id {\nI:Tin=22\n}\n}\nmaterials {\nmaterial-id {\n" + entries + "}\n}\n"


class MaterialSnapshots(unittest.TestCase):
    def compare(self, a, b, expected, *extra):
        with tempfile.TemporaryDirectory() as folder:
            first, second = Path(folder) / "a.cfg", Path(folder) / "b.cfg"
            first.write_bytes(a.replace("\n", "\r\n").encode("utf-8-sig"))
            second.write_bytes(b.encode())
            before = {p: p.read_bytes() for p in Path(folder).iterdir()}
            cmd = [sys.executable, "-I", "-B", "-X", "utf8", str(SCRIPT), "compare-materials", first, second, *extra]
            run = subprocess.run(cmd, cwd=folder, capture_output=True, encoding="utf-8", timeout=10)
            self.assertEqual({p: p.read_bytes() for p in Path(folder).iterdir()}, before)
            self.assertEqual(run.returncode, expected, run.stderr)
            return run.stderr if expected == 2 else json.loads(run.stdout)

    def test_symmetric_and_reordered(self):
        data = self.compare(cfg(IDS), cfg(dict(reversed(IDS.items()))), 0)
        self.assertEqual((data["status"], data["affected"]), ("MATCH", 0))
        self.assertEqual([r["werkstoff"] for r in data["rows"]], list(range(22000, 22018)))

    def test_cross_mod_swap_collision_and_missing_in_both(self):
        first = dict(IDS)
        del first["GtsrMatrix"]
        second = dict(first)
        second["GtsrBorsteel"], second["Other alloy"] = 900, first["GtsrBorsteel"]
        first["Other alloy"] = 900
        second["Tin"] = second["GtsrZinco"]
        del second["GtsrBronze"]
        data = self.compare(cfg(first), cfg(second), 1)
        rows = {r["name"]: r for r in data["rows"]}
        row = rows["GtsrBorsteel"]
        self.assertEqual(row["firstInSecond"], ["Other alloy"])
        self.assertEqual(row["secondInFirst"], ["Other alloy"])
        self.assertEqual(row["firstToolOnSecond"], "material-change")
        self.assertEqual(rows["GtsrMatrix"]["issues"], ["missing-first", "missing-second"])
        self.assertEqual(rows["GtsrBronze"]["firstToolOnSecond"], "unmapped")
        self.assertEqual(rows["GtsrZinco"]["firstToolOnSecond"], "ambiguous")
        self.assertEqual(data["duplicates"]["second"]["501"], ["GtsrZinco", "Tin"])

    def test_zero_is_a_request_for_assignment_and_never_a_part_id(self):
        auto = dict(IDS, GtsrMatrix=0, GtsrZinco=0)
        data = self.compare(cfg(auto), cfg(dict(auto, GtsrZinco=IDS["GtsrZinco"])), 1)
        rows = {r["name"]: r for r in data["rows"]}
        self.assertEqual(rows["GtsrMatrix"]["issues"], ["auto-first", "auto-second"])
        self.assertEqual(rows["GtsrMatrix"]["firstToolOnSecond"], "no-source-id")
        self.assertEqual(rows["GtsrZinco"]["issues"], ["auto-first"])
        self.assertEqual(rows["GtsrZinco"]["secondToolOnFirst"], "unmapped")
        self.assertFalse(any(data["duplicates"].values()))

    def test_ambiguous_name_and_run_flags_fail_closed(self):
        bad = cfg({"Tin": "2\nI:Tin=3"})
        self.assertIn("Duplicate material name", self.compare(bad, cfg(IDS), 2))
        self.assertIn("unrecognized arguments", self.compare(cfg(IDS), cfg(IDS), 2, "--execute"))
