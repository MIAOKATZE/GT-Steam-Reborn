"""Terminal navigation shared by the owned script and independent gallery queues.

Each visit names the view after one local click. No apply, production, construction
or other server command belongs in a visual walk.
"""
import re
from pathlib import Path


def critical_kinds():
    loader = Path(__file__).resolve().parents[3] / "src/main/java/com/miaokatze/gtsr/loader/MachineLoader.java"
    kinds = re.findall(r"new\s+MTECriticalMachine\(\s*MetaTileEntityID\.(CRITICAL_[A-Z_]+)\.ID",
                       loader.read_text(encoding="utf-8"))
    if len(set(kinds)) != 10 or len(kinds) != 10:
        raise ValueError(f"Review critical terminal registrations: {kinds}")
    return kinds


def visits(kind):
    if kind == "CRITICAL_LOOM":
        return (("project", None), ("parts", "materials"), ("equipment", "material_type"), ("back", "materials"))
    if kind == "CRITICAL_SUN":
        return (("overview", None), ("limit-draft", "limit_minus"), ("limit-reset", "limit_reset"))
    if kind == "CRITICAL_BATTERY":
        return (("overview", None), ("gas", "category1"), ("oxidizer", "category2"), ("oil", "category0"),
                ("special", "special_row"), ("library-back", "back_library"),
                ("fuel-draft", "fuel0_plus"), ("fuel-undo", "undo"),
                ("preset-b", "preset1"), ("preset-c", "preset2"), ("preset-a", "preset0"))
    # Solar product controls apply immediately. Turbine and archived controllers have no local tabs.
    return (("overview", None),)
