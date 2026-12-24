"""Sync the workbench material delta while preserving all released registry names and IDs."""
import argparse
from pathlib import Path
import json
import re


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "src/main/resources/assets/gtsr"
FILE = ASSETS / "isotope/materials.json"
PREFIX = "dev:gtsr/"
DEVICES = {"singularity_lead_box", "singularity_altered_decay_warehouse"}
# Retired suspensions and salt retain their original fluid IDs for stored tanks.
LEGACY = {
    "msr_irradiated_aluminium_magnesium_suspension", "msr_irradiated_lead_zinc_suspension",
    "msr_irradiated_nickel_chrome_suspension", "msr_naquadah_irradiated_metal_suspension",
    "msr_naquadria_irradiated_metal_suspension", "msr_tiberium_irradiated_metal_suspension",
    "msr_makeup_salt",
}
RETAINED = {"nuclide_putarget"}
SYMBOLS = """H He Li Be B C N O F Ne Na Mg Al Si P S Cl Ar K Ca Sc Ti V Cr Mn Fe Co Ni Cu Zn Ga Ge As Se Br Kr Rb
 Sr Y Zr Nb Mo Tc Ru Rh Pd Ag Cd In Sn Sb Te I Xe Cs Ba La Ce Pr Nd Pm Sm Eu Gd Tb Dy Ho Er Tm Yb Lu Hf Ta W Re Os
 Ir Pt Au Hg Tl Pb Bi Po At Rn Fr Ra Ac Th Pa U Np Pu Am Cm Bk Cf""".split()
NAMES = """Hydrogen Helium Lithium Beryllium Boron Carbon Nitrogen Oxygen Fluorine Neon Sodium Magnesium Aluminium
 Silicon Phosphorus Sulfur Chlorine Argon Potassium Calcium Scandium Titanium Vanadium Chromium Manganese Iron
 Cobalt Nickel Copper Zinc Gallium Germanium Arsenic Selenium Bromine Krypton Rubidium Strontium Yttrium Zirconium
 Niobium Molybdenum Technetium Ruthenium Rhodium Palladium Silver Cadmium Indium Tin Antimony Tellurium Iodine Xenon
 Caesium Barium Lanthanum Cerium Praseodymium Neodymium Promethium Samarium Europium Gadolinium Terbium Dysprosium
 Holmium Erbium Thulium Ytterbium Lutetium Hafnium Tantalum Tungsten Rhenium Osmium Iridium Platinum Gold Mercury
 Thallium Lead Bismuth Polonium Astatine Radon Francium Radium Actinium Thorium Protactinium Uranium Neptunium
 Plutonium Americium Curium Berkelium Californium""".split()
PROCESS = {
    "heavywater": ("Heavy Water", "D₂O"),
    "scrubbed_hydrogen": ("Alkali-Scrubbed Hydrogen", "H₂"),
    "deox_hydrogen": ("Deoxygenated Hydrogen", "H₂"),
    "dry_hydrogen": ("Dry Hydrogen", "H₂"),
    "high_purity_hydrogen": ("High-Purity Hydrogen", "H₂"),
    "msr_carrier_breakdown_liquor": ("Zirconium Carrier Salt Breakdown Liquor", ""),
    "msr_lithium7_fluoride": ("Molten Lithium 7 Fluoride", "⁷LiF"),
    "nuclide_feedli": ("Lithium Leachate", ""),
    "nuclide_stellar_anchor": ("Stellar Isotope Anchor Crystal", ""),
    "molten_be": ("Molten Beryllium", "Be"),
    "nuclide_naq_u_target": ("Uranium-Doped Naquadah Target", "Nq·²³⁸U"),
    "nuclide_naq_excited": ("Excited Naquadah", "Nqᵐ"),
    "nuclide_tib_u_target": ("Uranium-Naquadria Lattice Target", "Nq*·²³⁸U"),
    "nuclide_tib_meta": ("Metastable Tiberium Precursor", "Tibᵐ"),
    "nuclide_tr_meta": ("Metastable Tritanium Precursor", "Trᵐ"),
    "nuclide_nt_meta": ("Degenerate Neutronium Precursor", "Ntᵐ"),
}
PROMOTED_TO_DECAY = {
    "nuclide_tc99m", "nuclide_ho166m", "nuclide_ta180m",
    "nuclide_ir192m2", "nuclide_hf178m2", "nuclide_lu177m",
}
COMPOUNDS = {
    "msr_anhydrous_kf": "KF", "msr_crude_caesium_carbonate": "Cs₂CO₃",
    "msr_crude_strontium_carbonate": "SrCO₃", "msr_potassium_hydrate": "KF·xH₂O",
}
SUPER = str.maketrans("0123456789m", "⁰¹²³⁴⁵⁶⁷⁸⁹ᵐ")


def chemistry(key, slot):
    if key in PROCESS:
        return (*PROCESS[key], 0, 0)
    solid = slot["materialId"].startswith("solid")
    mid = slot["materialId"].removeprefix("solid").lower()
    atom = re.fullmatch(r"(molten_)?([a-z]{1,2})(\d+)(m\d*)?(_crit)?", mid)
    if not atom:
        return None, COMPOUNDS.get(key, ""), 0, 0
    symbol = atom[2].capitalize()
    z = SYMBOLS.index(symbol) + 1
    mass = atom[3] + (atom[4] or "")
    sharp = bool(atom[5] and (slot.get("formula", "").endswith("#") or "#" in slot.get("name", "")))
    prefix = "Molten " if atom[1] else "" if sharp else "Critical " if atom[5] else "Solid " if solid else ""
    name = prefix + NAMES[z - 1] + " " + mass + ("#" if sharp else "")
    formula = mass.translate(SUPER) + symbol + ("#" if sharp else "")
    return name, formula, z, int(atom[3]) - z


def assemble(pages, workbench):
    data = json.loads(FILE.read_text("utf8"))
    metals = {m["key"] + "_" + form for m in data["metals"] for form in m["forms"]}
    catalog = {}
    for path in sorted((workbench / "library").glob("*.json")):
        catalog.update(json.loads(path.read_text("utf8")).get("developmentMaterials", {}))
    slots = {s["registry"].removeprefix(PREFIX): s for v in pages.values() for s in v["inputs"] + v["outputs"]
             if s["registry"].startswith(PREFIX)}
    decays = {v["inputs"][0]["registry"].removeprefix(PREFIX): v for v in pages.values()
              if v["machine"] == "同位素衰变" and v["inputs"][0]["kind"] == "item"
              and v["inputs"][0]["registry"].startswith(PREFIX)}
    labels = {"zh_CN": {}, "en_US": {}}
    families = {s["key"]: family for family, specs in data.items() for s in specs if family != "metals"}
    specs = {s["key"]: s for rows in data.values() for s in rows}
    if families.keys() - slots.keys() != LEGACY | RETAINED:
        raise ValueError("Review registry migration for " + str((families.keys() - slots.keys()) ^ (LEGACY | RETAINED)))
    for key in LEGACY:
        specs[key]["legacy"] = True
    # The retired plutonium fraction contained only rhodium-103.
    specs["nuclide_putarget"]["formula"] = "¹⁰³Rh"
    for key in sorted(slots.keys() - metals - DEVICES):
        slot = slots[key]
        plan = catalog[PREFIX + key]["plan"]
        family = "fluids" if slot["kind"] == "fluid" else "decays" if key in decays else "powders"
        en, formula, z, n = chemistry(key, slot)
        if key.endswith("target") and key.startswith("nuclide_") and not formula:
            formula = slot["formula"]
        if not en and plan.get("en"):
            en, formula = plan["en"], plan.get("formula", "")
        if slot.get("formula") and formula != slot["formula"] and formula.rstrip("#") != slot["formula"]:
            raise ValueError((key, slot["formula"], formula))
        rgb = int(plan["rgb"][1:], 16)
        radio = bool(plan.get("radioactive"))
        if key in specs:
            if families[key] != family:
                if key in PROMOTED_TO_DECAY and families[key] == "powders" and family == "decays":
                    old = specs[key]
                    data["powders"] = [s for s in data["powders"] if s["key"] != key]
                    spec = dict(key=key, name=old["name"], rgb=old["rgb"], radiation=old["radiation"])
                    data["decays"].append(spec)
                    specs[key] = spec
                    families[key] = "decays"
                else:
                    raise ValueError("Changed registry type: " + key)
            else:
                spec = specs[key]
            if family == "powders" and z and (spec["protons"], spec["neutrons"]) != (z, n):
                raise ValueError("Wrong isotope mass or charge: " + key)
            if family == "fluids" and spec["gas"] != (plan["phase"] == "gas"):
                raise ValueError("Wrong gas state: " + key)
        else:
            if not en:
                raise ValueError("Missing translation for " + key)
            name = ("gtsr_industrial_" + key if family == "fluids" else
                    "Gtsr" + "".join(p.capitalize() for p in key.split("_")))
            # Thaumic Tinkerer adds every ore name containing Seed to infused crop loot.
            if key.endswith("_nanite_seed"):
                name = name.removesuffix("Seed") + "Substrate"
            spec = dict(key=key, name=name, rgb=rgb, radiation=int(radio))
            if family == "fluids":
                molten = key.startswith("molten_") or key == "msr_lithium7_fluoride"
                spec.update(en=en, temperature=1000 if molten else 295, gas=plan["phase"] == "gas")
                if molten:
                    spec["molten"] = True
            elif family == "powders":
                spec.update(en=en, protons=z, neutrons=n, formula=formula)
            data[family].append(spec)
        if key.endswith("_nanite_seed"):
            spec["radiation"] = int(radio)
        if formula:
            spec["formula"] = formula
        if family == "decays":
            row = decays[key]
            target, = row["outputs"]
            # GT does not have enums for electron capture or isomeric transition.
            rtype = row["reaction"]["type"]
            mode = ("Alpha" if rtype.startswith("α") or spec.get("mode") == "Alpha"
                    else "BetaMinus" if rtype.startswith("β⁻") else "Unknown")
            seconds, = (c["value"] for c in row["nativeConditions"] if c["key"] == "half-life")
            spec.update(mode=mode, seconds=seconds, target=target["registry"].removeprefix(PREFIX),
                        meta=target.get("meta", 0))
        for locale, out in labels.items():
            cn = locale == "zh_CN"
            name = spec["name"]
            if family == "decays":
                out["item.dust" + name + ".name"] = slot["name"] if cn else en + " Dust"
                out["gtplusplus.item.dust" + name + ".decay_result"] = (
                    "衰变产物为" + target["name"] if cn else "Decays into %s")
            elif family == "fluids":
                out["fluid." + name] = out["Material." + name] = slot["name"] if cn else spec["en"]
            else:
                out["Material." + name.lower()] = slot["name"].removesuffix("粉") if cn else spec["en"]
    if set(decays) != {s["key"] for s in data["decays"]}:
        raise ValueError("Missing item decay")
    return data, labels


def render(data):
    def row(s):
        return json.dumps(s, ensure_ascii=False, separators=(",", ":"))
    return "{\n" + ",\n".join(
        f'  "{family}": [\n    ' + ",\n    ".join(map(row, specs)) + "\n  ]"
        for family, specs in data.items()) + "\n}\n"


if __name__ == "__main__":
    from isotope_recipes import WORKBENCH, load_pages
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--workbench", type=Path, default=WORKBENCH)
    parser.add_argument("--write", action="store_true", help="Write catalog and missing localization fragments")
    args = parser.parse_args()
    data, labels = assemble(load_pages(args.workbench), args.workbench)
    expected = render(data)
    if args.write:
        FILE.write_text(expected, encoding="utf8", newline="\n")
    elif FILE.read_text("utf8") != expected:
        raise SystemExit("Stale isotope material catalog")
    for locale, entries in labels.items():
        existing = (ASSETS / "lang" / (locale + ".lang")).read_text("utf8").splitlines()
        actual = dict(line.partition("=")[::2] for line in existing if "=" in line)
        stale = [key for key in entries if key in actual and actual[key] != entries[key]]
        if stale:
            raise SystemExit(f"Review {locale} material names: {stale}")
        missing = entries.keys() - actual.keys()
        if missing and not args.write:
            raise SystemExit("Missing " + locale + " material names: " + str(sorted(missing)))
        if missing:
            target = ROOT / "build" / ("stage2-materials-" + locale + ".lang")
            target.parent.mkdir(exist_ok=True)
            target.write_text("".join(f"{k}={entries[k]}\n" for k in sorted(missing)), encoding="utf8")
    print({key: len(values) for key, values in data.items()})
