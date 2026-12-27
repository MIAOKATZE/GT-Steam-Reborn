"""Verify the 22 imported echoes against the author archive or an explicit local release revision."""
import argparse
import hashlib
import io
import json
import pathlib
import re
import subprocess
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
RIG = "model/assets/gtsr/liminal"
ASSETS = "src/main/resources/assets/gtsr/liminal"
parser = argparse.ArgumentParser(description=__doc__)
origin = parser.add_mutually_exclusive_group()
origin.add_argument("--source", type=pathlib.Path, help="Author's mobV1 directory")
origin.add_argument("--baseline", help="Compare retained assets to this local GTSR Git revision")
parser.add_argument("--copy", action="store_true", help="Import from the author directory before comparing")
parser.add_argument("--verbose", action="store_true")
args = parser.parse_args()

enum = (ROOT / "src/main/java/com/miaokatze/gtsr/common/dimension/prosperity/echo/EchoKind.java").read_text("utf-8")
codes = re.findall(r'"((?:dr|di|do)-\d\d)"[^\n]+BattleStyle\.(?:AUTHORED|CONTROLLED)', enum)
assert len(set(codes)) == len(codes) == 22
archive = None
if args.baseline:
    if args.copy:
        parser.error("--copy needs an author directory")
    revision = subprocess.check_output(
        ["git", "rev-parse", "--verify", "--end-of-options", args.baseline + "^{commit}"], cwd=ROOT, text=True
    ).strip()
    paths = [f"{folder}/{code}" for folder in (RIG, ASSETS) for code in codes]
    data = subprocess.check_output(["git", "archive", "--format=zip", revision, "--", *paths], cwd=ROOT)
    archive = zipfile.ZipFile(io.BytesIO(data))
    reference = {"revision": revision}
else:
    root = args.source or next((ROOT.parent / "GT-Outpost/plan/model").glob("mobV1*"), None)
    if root is None or not root.is_dir():
        parser.error("Author archive unavailable. Specify --source or compare to a release with --baseline <tag>.")
    reference = {"source": str(root)}

records = []
for code in codes:
    files = [f"models/{code}.obj", "models/rig_animation.json", f"textures/model/{code}.png"]
    if code == "do-02":
        # The observer is driven by ObserverClock. Never re-import the retired skill table.
        assert not (ROOT / ASSETS / code / "code/behavior.json").exists(), "stale observer skill table"
        files.append("textures/model/do-02_alt.png")
    else:
        files.append("code/behavior.json")
    source = None if archive else next(p for p in root.iterdir() if p.name.startswith(code.upper()))
    expected = {}
    for rel in files:
        path = f"{RIG if rel.endswith('.obj') else ASSETS}/{code}/{rel}"
        expected[rel] = archive.read(path) if archive else (source / rel).read_bytes()

    rig = json.loads(expected["models/rig_animation.json"])
    groups = {g["name"] for g in rig["groups"]}
    obj = expected[files[0]].decode("utf-8")
    assert all(line.split()[1] in groups for line in obj.splitlines() if line.startswith("g ")), code
    if "code/behavior.json" in expected:
        behavior = json.loads(expected["code/behavior.json"])
        assert all(s["clip"] in rig["animations"] for s in behavior["skills"]), code
    for rel, original in expected.items():
        dst = ROOT / (RIG if rel.endswith(".obj") else ASSETS) / code / rel
        if args.copy:
            dst.parent.mkdir(parents=True, exist_ok=True)
            dst.write_bytes(original)
        assert original == dst.read_bytes(), str(dst)
        records.append({"code": code, "path": rel, "sha256": hashlib.sha256(original).hexdigest()})

print(json.dumps({**reference, "appended": len(codes), "files": len(records),
                  "hashes": records if args.verbose else "all-identical"}, ensure_ascii=False))
