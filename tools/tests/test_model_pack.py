"""Check the source/runtime split independently of the Gradle compilers."""
from fnmatch import fnmatchcase
from hashlib import sha256
import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / "src/main/resources"
MODELS = ROOT / "model"
PACK = ROOT / "modelpack"


class ModelPackContracts(unittest.TestCase):
    def test_published_artwork(self):
        active = set((RESOURCES / "assets/gtsr/liminal/active-models.txt").read_text().split())
        rules = json.loads((ROOT / "LICENSES/asset-scope.json").read_bytes())["rules"]
        expected = set()
        for source in MODELS.rglob("*"):
            if not source.is_file():
                continue
            path = source.relative_to(MODELS)
            self.assertFalse((RESOURCES / path).exists(), path)
            if path.parts[2] == "liminal":
                if path.parts[3] not in active:
                    continue
                output = path.with_suffix(".rigmesh") if path.suffix == ".obj" else path
                expected.add(("encounter", output))
                if path.suffix == ".mtl":
                    self.assertEqual(source.read_bytes(), (PACK / "encounter" / output).read_bytes())
            elif path.suffix == ".obj":
                expected.add(("weapon", path.with_suffix(".weaponmesh")))
            else:
                self.assertTrue(path.name.endswith(".geometry.json"), path)
                expected.add(("critical", path.with_suffix(".gcjb")))
        installed = [f.relative_to(PACK) for f in PACK.glob("*/assets/**/*") if f.is_file()]
        actual = {(path.parts[0], Path(*path.parts[1:])) for path in installed}
        self.assertEqual(expected, actual)
        artwork = [p.relative_to(MODELS) for p in MODELS.rglob("*") if p.is_file()]
        for path in artwork + [path for _, path in actual]:
            matches = [rule["license"] for rule in rules if fnmatchcase(path.as_posix(), rule["pattern"])]
            self.assertEqual(matches[-1:], ["CC-BY-NC-ND-4.0"], path)

    def test_historical_critical_bindings(self):
        bindings = json.loads((RESOURCES / "assets/gtsr/critical/source-sha256.json").read_bytes())["files"]
        for model in (MODELS / "assets/gtsr/critical/models").glob("*.geometry.json"):
            key = "src/main/resources/" + model.relative_to(MODELS).as_posix()
            self.assertEqual(bindings[key], sha256(model.read_bytes()).hexdigest(), key)
