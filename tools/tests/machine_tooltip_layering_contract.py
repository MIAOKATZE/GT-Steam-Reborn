"""Verify Core machine dispatch before GT description assembly."""
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/miaokatze/gtsr/client/tooltip'
for name in ('GTSRMachineTooltips', 'GTSRMachineTooltipProfiles', 'GTSRMachineTooltipNotes'):
    assert not (SOURCE / (name + '.java')).exists(), name
handler = (SOURCE / 'GTSRTooltipHandler.java').read_text(encoding='utf-8')
assert 'rewrite(' not in handler and 'GuiScreen' not in handler
catalog = (SOURCE / 'GTSRReviewedPages.java').read_text(encoding='utf-8')
for retired in ('MachineTooltipPages.apply(', 'indexOfSubList(', 'removeOwned(', '.addInformation(', '.getDescription('):
    assert retired not in handler + catalog, retired
loader = (SOURCE.parents[1] / "loader/MachineLoader.java").read_text(encoding="utf-8")
registered = set(re.findall(r"GTSRItemList\.(\w+)", loader))
assert "MachineTooltipPages.register(item," in catalog
assert "TooltipCatalog.render(" in catalog


def check_catalog(language):
    path = ROOT / 'src/main/resources/assets/gtsr/tooltip' / f'{language}.json'
    items = json.loads(path.read_text(encoding='utf-8'))['items']
    assert len({p["id"] for p in items}) == len(items), language
    machines = {}
    for page in items:
        tiers = page["tiers"]
        assert tiers.get("common") and all(tiers.values()), (language, page["id"])
        assert "detail" not in tiers or "quick" in tiers, (language, page["id"])
        name = page["owner"].get("machine")
        if name is None:
            continue
        assert name not in machines, (language, name)
        machines[name] = page
        # Core appends the native LSHIFT structure prompt. Other Shift actions (e.g. sneaking) are valid.
        for tier, blocks in tiers.items():
            for block in blocks:
                text = block.get("text", "")
                assert not re.search(r"shift.*(?:结构|structure)", text, re.I), (language, name, tier, text)
    assert registered and registered == set(machines), (language, registered ^ set(machines))
    for name in ("SingularitySteamCompartment", "SingularitySteamOutputCompartment"):
        text = " ".join(b.get("text", "") for b in machines[name]["tiers"]["common"])
        assert text.count("8,000,000") >= 2 and "512,000" not in text, (language, name)
    for name in ("SteamSingularityEntangler", "MegaSteamTurbineArray", "CriticalSolar",
                 "CriticalSingularityCompressor", "SingularityNeutronSource", "SingularityProtonSource",
                 "SingularityFluidFuelReactor", "DecayWarehouse"):
        assert set(machines[name]["tiers"]) == {"common", "detail", "quick"}, (language, name)
    return {name: (page["id"], set(page["tiers"])) for name, page in machines.items()}


assert check_catalog('zh_CN') == check_catalog('en_US'), "Machine identity or tier mismatch across locales"
for path in (ROOT / "src/main/java/com/miaokatze/gtsr/common/machine").rglob("*.java"):
    for body in re.findall(r"MultiblockTooltipBuilder\s+createTooltip\(\)\s*\{(.*?)\n    }",
                           path.read_text(encoding="utf-8"), re.S):
        assert not re.search(r"\.(?:addMachineType|addInfo)\s*\(", body), path
print(f"PASS: {len(registered)} bilingual machine identities, component-only normal views and native structure prompts")
