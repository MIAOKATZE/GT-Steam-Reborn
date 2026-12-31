"""Check persistent cell damage assignments against the production material catalogs."""
import hashlib
import json
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/gtsr"
AIR = ROOT / "src/main/java/com/miaokatze/gtsr/common/dimension/prosperity/air/GTSRProsperityAirMaterials.java"
SLOTS = (ASSETS / "industrial/material-cells.txt").read_text(encoding="utf-8").splitlines()


class MaterialCellContracts(unittest.TestCase):
    def test_append_only_damage_numbers(self):
        # Each line is one saved damage value. Append new names after the frozen range, never reuse a retired slot.
        frozen = "\n".join(SLOTS[:412]) + "\n"
        self.assertEqual(hashlib.sha256(frozen.encode("utf-8")).hexdigest(),
                         "c1f37cbe19fc6164e511d5665cd846deff501ba088e8508a6ba037ad283a5653")
        self.assertEqual(SLOTS[412], "gtsr_industrial_msr_prepressurized_liquid_hydrogen")
        self.assertLess(len(SLOTS), 32767)  # Forge wildcard damage
        for line in SLOTS:
            self.assertRegex(line, r"^!?[a-z0-9][a-z0-9_.-]*$")
        self.assertEqual(len(SLOTS), len({line.lstrip("!") for line in SLOTS}))

    def test_active_and_retired_slots_match_native_registration(self):
        names = re.findall(r'\bregister(?:Liquid)?\(\s*"([^"]+)"', AIR.read_text(encoding="utf-8"))
        industrial = json.loads((ASSETS / "industrial/r6-recipes.json").read_text(encoding="utf-8"))
        isotope = json.loads((ASSETS / "isotope/materials.json").read_text(encoding="utf-8"))
        names.extend(("!" if row.get("retired") else "") + row["name"]
                     for row in industrial["materials"] if row["phase"] != "dust")
        names.extend(("!" if row.get("legacy") else "") + row["name"] for row in isotope["fluids"])
        self.assertCountEqual(SLOTS, names)


if __name__ == "__main__":
    unittest.main()
