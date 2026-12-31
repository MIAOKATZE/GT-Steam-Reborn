"""Export the effective GTSR workbench catalog without touching a user's review DB."""

import argparse
import collections
import json
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
WORKBENCH = ROOT.parent / "ToolGT-配方展示"
ASSETS = ROOT / "src/main/resources/assets/gtsr/isotope"
NATIVE_ORES = {"circuitMAX", "dustCryotheum"}
MAPS = {
    "gtsr.recipe.isotopesource": "activation", "gtsr.recipe.protonsource": "proton",
    "gtsr:singularity_reactor": "reactor", "gtsr.recipe.stellar_irradiation": "stellar",
    "gtsr.recipe.warehouse_decay": "decay", "gt.recipe.isotope-decay": "decay",
    **{"gt.recipe." + style: name + "Recipes" for style, name in {
        "laserengraver": "laserEngraver", "nanoforge": "nanoForge", "fluidchemicaleactor": "chemicalPlant",
        "fusionreactor": "fusion", "multicentrifuge": "centrifugeNonCell",
        "fluidextractor": "fluidExtraction", "fluidsolidifier": "fluidSolidifier",
        "largechemicalreactor": "multiblockChemicalReactor", "multidehydrator": "chemicalDehydratorNonCell",
        "alloyblastsmelter": "alloyBlastSmelter", "mixer": "mixer", "centrifuge": "centrifuge",
        "distillationtower": "distillationTower", "blastfurnace": "blastFurnace", "assembler": "assembler",
        "sifter": "sifter", "autoclave": "autoclave", "electrolyzer": "electrolyzer",
        "chemicalreactor": "chemicalReactor", "chemicalbath": "chemicalBath", "fluidheater": "fluidHeater",
        "multimixer": "mixerNonCell", "vacuumfreezer": "vacuumFreezer", "chemicaldehydrator": "chemicalDehydrator",
    }.items()},
}


def load_pages(workbench=WORKBENCH, before="z-salt-phase~"):
    sys.path.insert(0, str(workbench.resolve()))
    try:
        from importers.salt_round3 import baseline
        return baseline(workbench / "library" / before)
    finally:
        sys.path.pop(0)


def convert(pages, metals):
    def key(slot):
        if slot.get("oreDictionary") in NATIVE_ORES:
            return slot["oreDictionary"]
        name = slot["registry"].removeprefix("dev:gtsr/")
        base, _, form = name.rpartition("_")
        if base in metals and form in metals[base]:
            return base + "." + form
        return name

    def port(slot):
        if slot.get("nbt") or (slot.get("tool") and slot["kind"] != "item"):
            raise ValueError(slot)
        data = dict(key=key(slot), amount=0 if slot.get("tool") else slot["amount"])
        if slot["kind"] == "fluid":
            data["fluid"] = True
        elif slot.get("meta") and data["key"] not in NATIVE_ORES:
            data["meta"] = slot["meta"]
        if slot.get("alternatives"):
            data["alternatives"] = [key(s) for s in slot["alternatives"]]
        if not slot.get("tool") and slot.get("chance", 10000) != 10000:
            data["chance"] = slot["chance"]
        return data

    for rid, body in pages.items():
        style = body["style"]
        machine = style if style.endswith("Recipes") else MAPS[style]
        row = dict(id=rid, map=machine, ticks=body["ticks"], eut=body["eut"],
                   inputs=list(map(port, body["inputs"])), outputs=list(map(port, body["outputs"])))
        for c in body.get("nativeConditions", []):
            field = {"half-life": "half_life"}.get(c["key"], c["key"])
            if field not in ("half_life", "nke_range", "pke_range", "coil_heat", "fusion_threshold",
                             "nano_forge_tier", "chemplant_casing_tier"):
                raise ValueError((rid, field))
            row[field] = c["value"]
        # Imported GT item decays only supply a display label. Their timing belongs to the live recipe.
        if machine == "decay" and not row["inputs"][0].get("fluid") and ":" in row["inputs"][0]["key"]:
            row.pop("half_life", None)
        if "reaction" in body:
            row["reaction"] = body["reaction"]
        if machine == "reactor":
            if body["steamMultiplier"] != body["heatMultiplier"]:
                raise ValueError(rid)
            row["multiplier"] = body["heatMultiplier"]
        yield row


def export(workbench):
    metal_specs = json.loads((ASSETS / "materials.json").read_text(encoding="utf8"))["metals"]
    metals = {s["key"]: s["forms"] for s in metal_specs}
    rows = list(convert(load_pages(workbench), metals))
    # A pre-upgrade tank may still contain the retired intermediate. Keep
    # its consuming step hidden and never reintroduce the producing step.
    previous = load_pages(workbench, "z-salt-phase1.json")
    retired = {k: v for k, v in previous.items() if k == "gtsr:ev-salt/strip-remix" or any(
        "_irradiated_" in s["registry"] for s in v["inputs"])}
    for row in convert(retired, metals):
        row["id"] += "-legacy"
        row["legacy"] = True
        rows.append(row)
    return rows


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--workbench", type=Path, default=WORKBENCH)
    cli.add_argument("--write", action="store_true")
    args = cli.parse_args()
    rows = export(args.workbench)
    print(len(rows), collections.Counter(row["map"] for row in rows))
    target = ASSETS / "recipes.json"
    if args.write:
        lines = [json.dumps(r, separators=(",", ":"), ensure_ascii=False) for r in rows]
        target.write_text("[\n  " + ",\n  ".join(lines) + "\n]\n", encoding="utf8")
    elif rows != json.loads(target.read_text(encoding="utf8")):
        raise SystemExit("Workbench recipes differ from runtime")
