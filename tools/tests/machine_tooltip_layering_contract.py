"""Verify Core machine dispatch before GT description assembly."""
from pathlib import Path
import json
import re

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'src/main/java/com/miaokatze/gtsr/client/tooltip'
OUT = ROOT / 'build/v2013-tooltips'
OUT.mkdir(parents=True, exist_ok=True)
for name in ('GTSRMachineTooltips', 'GTSRMachineTooltipProfiles', 'GTSRMachineTooltipNotes'):
    assert not (SOURCE / (name + '.java')).exists(), name
handler = (SOURCE / 'GTSRTooltipHandler.java').read_text(encoding='utf-8')
assert 'rewrite(' not in handler and 'GuiScreen' not in handler
catalog = (SOURCE / 'GTSRReviewedPages.java').read_text(encoding='utf-8')
for retired in ('MachineTooltipPages.apply(', 'indexOfSubList(', 'removeOwned(', '.addInformation(', '.getDescription('):
    assert retired not in handler + catalog, retired
doc = json.loads((ROOT / 'src/main/resources/assets/gtsr/tooltip/zh_CN.json').read_text(encoding='utf-8'))
loader = (SOURCE.parents[1] / "loader/MachineLoader.java").read_text(encoding="utf-8")
registered = set(re.findall(r"GTSRItemList\.(\w+)", loader))
machines = [p["owner"]["machine"] for p in doc["items"] if "machine" in p["owner"]]
assert registered and registered == set(machines) and len(machines) == len(registered), registered ^ set(machines)
for page in doc["items"]:
    tiers = page["tiers"]
    assert tiers.get("common") and all(tiers.values()), page["id"]
    assert "detail" not in tiers or "quick" in tiers, page["id"]
entangler, = [p for p in doc['items'] if p['owner'].get('machine') == 'SteamSingularityEntangler']
assert all(entangler['tiers'][tier] for tier in ('common', 'detail', 'quick'))
assert "MachineTooltipPages.register(item," in catalog
assert "TooltipCatalog.render(" in catalog
assert len({p["id"] for p in doc["items"]}) == len(doc["items"])
for name in ("SingularitySteamCompartment", "SingularitySteamOutputCompartment"):
    page, = [p for p in doc["items"] if p["owner"].get("machine") == name]
    text = " ".join(b.get("text", "") for b in page["tiers"]["common"])
    assert text.count("8,000,000") >= 2 and "512,000" not in text, name
for name in ("MegaSteamTurbineArray", "CriticalSolar", "CriticalSingularityCompressor"):
    page, = [p for p in doc["items"] if p["owner"].get("machine") == name]
    assert set(page["tiers"]) == {"common", "detail", "quick"}
for path in (ROOT / "src/main/java/com/miaokatze/gtsr/common/machine").rglob("*.java"):
    for body in re.findall(r"MultiblockTooltipBuilder createTooltip\(\) \{(.*?)\n    }",path.read_text(encoding="utf-8"),re.S):
        assert ".addMachineType(" not in body and ".addInfo(" not in body, path
print("PASS: explicit machine identities, component-only normal views and distinct structure definitions")
