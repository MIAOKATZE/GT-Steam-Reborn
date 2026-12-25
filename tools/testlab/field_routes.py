# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
"""Build a site queue from the installed source catalog. No client, world or account access."""
from __future__ import annotations

import argparse
import gzip
import json
from pathlib import Path


def select(value):
    out = []
    for part in value.split(","):
        first, _, last = part.partition("-")
        lo, hi = int(first), int(last or first)
        if not 1 <= lo <= hi <= 76:
            raise ValueError(f"Expected a catalog interval, got {part!r}")
        out.extend(range(lo, hi + 1))
    if len(set(out)) != len(out):
        raise ValueError("Duplicate site number")
    return out


def goals(index, prefab, data):
    if index == 3:
        return ["king"]
    nodes = [n for n in data.get("nodes", ()) if n.get("role") in ("memory", "story")]
    if index == 1:
        return ["west-pressure", "east-flow", "north-shift", "foundry-boss"]
    if index == 2:
        return ["weaving-log", "factory-boss"]
    if index == 54:
        return ["core-story-reading"]
    if index >= 65:
        chest, = data["lootPlan7"]
        return [chest["id"], "@return"]
    if index >= 55:
        elite, = [n for n in data["spawns"] if n.get("role") == "boss"]
        return [elite["id"]]
    if not nodes:
        raise ValueError(f"{prefab} has no reading station")
    return [next(n["id"] for n in nodes if n.get("approach"))]


def plan(directory, sites, clips, seals=False):
    catalog = json.loads((directory / "catalog.json").read_text(encoding="utf8"))["structures"]
    if not set(clips) <= set(sites):
        raise ValueError("Capture selection must be in this batch")
    if seals and 55 not in sites:
        raise ValueError("Seal trial requires pressure_registry (55)")
    output = []
    for index in sites:
        name = catalog[index - 1]["id"]
        source = directory / "prefabs" / f"{name}-v0.json.gz"
        meta = json.loads(gzip.decompress(source.read_bytes()))["metadata"]
        targets = goals(index, name, meta)
        if seals and index == 55:
            cages = [n["id"] for n in meta["spawnerPlan"]]
            if name != "pressure_registry" or len(cages) != 3:
                raise ValueError("Expected three registry cages")
            targets = ["@public", *cages, "@vault", *targets]
        ids = {v["id"] for group in ("nodes", "lootPlan7", "spawns", "spawnerPlan") for v in meta.get(group, [])}
        missing = set(targets) - ids - {"@return", "@vault", "@public"}
        if missing:
            raise ValueError(f"Unbound landmarks in {name}: {missing}")
        output.append(dict(number=index, site=name, goals=targets, capture=100 if index in clips else 0))
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sites", type=select, required=True, help="catalog IDs such as 65-76,4,24,55")
    parser.add_argument("--film", type=select, default=[], help="save a short arrival clip at these sites")
    parser.add_argument("--gaze", action="store_true", help="follow a final stop at 54 with one live gaze shot")
    parser.add_argument("--guard", action="store_true", help="walk into the last guard platform and verify assisted defeats")
    parser.add_argument("--hatch", action="store_true", help="wait for the first natural factory hatch after activation")
    parser.add_argument("--clear-pit", action="store_true", help="assist defeats of factory defenders before --hatch")
    parser.add_argument("--seals", action="store_true", help="visit the public cache, three cages and IV vault at 55")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2] / "src/main/resources/assets/gtsr/remaster"
    routes = plan(root, args.sites, args.film, args.seals)
    if args.guard:
        tree = next((i for i,r in enumerate(routes) if r["site"] == "forgotten_lake_court"), None)
        if tree is None or len(routes) >= 76:
            parser.error("--guard requires a tree walk and a free queue slot")
        routes.insert(tree+1, dict(routes[tree], guardTrial=True, goals=["last-platform"]))
    if args.clear_pit and not args.hatch:
        parser.error("--clear-pit requires --hatch")
    if args.hatch:
        if 2 not in args.sites:
            parser.error("--hatch requires site 2")
        factory = next(r for r in routes if r["site"] == "subsided_factory")
        factory["hatch"] = True
        if args.clear_pit:
            factory["clearPit"] = True
    if args.gaze:
        if routes[-1]["number"] != 54:
            parser.error("--gaze requires site 54 last")
        queue = json.loads(Path(__file__).with_name("archive.json").read_text(encoding="utf8"))
        routes[-1]["gaze"] = next(s for s in queue if s["skill"] == 6 and s.get("turn") and not s.get("eye"))
    with args.output.open("x", encoding="utf8") as file:
        json.dump(routes, file, indent=2)
        file.write("\n")


if __name__ == "__main__":
    main()
