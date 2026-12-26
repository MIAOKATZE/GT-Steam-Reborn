#!/usr/bin/env python3
"""Check the reobfuscated GTSR pair against the same build's source sets."""
from __future__ import annotations

import argparse
from collections import Counter
import hashlib
from io import BytesIO
import json
from pathlib import Path
import re
import zipfile
import zlib

if __package__:
    from .verify_gtsr_boundaries import verify_jar_client_boundaries
else:
    from verify_gtsr_boundaries import verify_jar_client_boundaries


ROOT = Path(__file__).resolve().parents[1]
MANIFEST = "META-INF/MANIFEST.MF"
SPI = "com.miaokatze.gtsr.main.LabLifecycle"
SERVICE = "META-INF/services/" + SPI
PROVIDER = "com.miaokatze.gtsr.common.dimension.testlab.TestLabSupport"
MOD = "com/miaokatze/gtsr/"
# Biome searches, altar lookup and structure sampling are gameplay algorithms.
GAMEPLAY_PROBES = {
    MOD + "common/dimension/framework/GTSRBiomeAuthority$EntryProbe.class",
    MOD + "common/dimension/prosperity/altar/SavedAltarCandidateProbe.class",
    MOD + "common/dimension/prosperity/altar/SavedAltarCandidateProbe$Result.class",
}
FORBIDDEN = re.compile(r"(^|/)(test|tests|testlab|jqwik|junit|jupiter|probe|probes)/|testlab|\.jar$", re.I)
TEST_CLASS = re.compile(r"Probe|Fixture|/Test|Tests?(?:\$|\.class$)")
TEST_LINK = re.compile(rb"org/junit/|net/jqwik/|junit/framework/|/testlab/|/test/")


def entries(jar: zipfile.ZipFile) -> set[str]:
    counts = Counter(jar.namelist())
    for name, count in counts.items():
        if count != 1 or "\\" in name or name.startswith("/") or ".." in name.split("/"):
            raise ValueError(f"Duplicate or invalid entry in {jar.filename}: {name}")
    return {n for n in counts if not n.endswith("/")}


def manifest(jar: zipfile.ZipFile) -> dict[str, str]:
    # Continuations can split a UTF-8 sequence. Only the main section identifies the JAR.
    text = re.sub(rb"\r?\n ", b"", jar.read(MANIFEST)).decode("utf-8")
    fields = {}
    for line in text.splitlines():
        if not line:
            break
        key, sep, value = line.partition(": ")
        if not sep or key.lower() in fields:
            raise ValueError(f"Invalid manifest field in {jar.filename}: {key}")
        fields[key.lower()] = value
    return fields


def class_inventory(root: Path, source_set: str) -> set[str]:
    classes = root / "build/classes/java" / source_set
    result = {p.relative_to(classes).as_posix() for p in classes.rglob("*.class")}
    source = root / "src" / source_set / "java"
    expected = {p.relative_to(source).with_suffix(".class").as_posix() for p in source.rglob("*.java")}
    top_level = {n for n in result if "$" not in n}
    if not expected or expected != top_level:
        raise ValueError(f"Stale or incomplete {source_set} output: {sorted(expected ^ top_level)[:5]}")
    return result


def quest_leaves(base: zipfile.ZipFile, full: zipfile.ZipFile, root: Path):
    """The testlab parity check compares the two archives. Also compare each native leaf with its author bytes."""
    prefix = "assets/gtsr/bqquests/"
    source = root / "src/main/resources"
    index = prefix + "index.json"
    bundle = prefix + "leaves.zip"
    branches = tuple(prefix + name + "/" for name in ("Quests", "QuestLines"))
    if not (source / index).is_file() and MOD + "crossmod/bq/BqQuestInjector.class" not in base.namelist():
        return
    for jar in (base, full):
        # The runtime deliberately recognizes loose directory entries, including empty ones.
        if any(name.startswith(branches) for name in jar.namelist()):
            raise ValueError("Loose BQ resources in runtime JAR")
    data = (source / index).read_bytes()
    if base.read(index) != data:
        raise ValueError("Changed BQ manifest")
    expected = {p.relative_to(source).as_posix(): p for branch in branches
                for p in (source / branch).rglob("*") if p.is_file()}
    if any(not name.endswith(".json") for name in expected):
        raise ValueError("Unexpected non-JSON BQ leaf")
    required = set()
    for line in json.loads(data)["questLines"]:
        required.add(line["lineFile"])
        for entry in line["entries"]:
            required.update((entry["questFile"], entry["entryFile"]))
    missing = required.difference(expected)
    if missing:
        raise ValueError(f"Missing BQ source: {sorted(missing)[:3]}")
    with zipfile.ZipFile(BytesIO(base.read(bundle))) as inner:
        names = entries(inner)
        if names != expected.keys() or not 0 < len(names) <= 8192:
            raise ValueError(f"BQ archive inventory: {sorted(names ^ expected.keys())[:3]}")
        remaining = 32 * 1024 * 1024
        for path, original in expected.items():
            item = inner.getinfo(path)
            if not 0 < item.file_size <= min(remaining, 4 * 1024 * 1024) or item.compress_type != zipfile.ZIP_STORED:
                raise ValueError(f"Invalid BQ archive entry: {path}")
            if inner.read(item) != original.read_bytes():
                raise ValueError(f"Changed BQ leaf: {path}")
            remaining -= item.file_size


def verify(normal: Path, testlab: Path, *, root: Path = ROOT, release: bool = False,
           expected_commit: str | None = None) -> dict:
    if any(p.name.endswith(("-dev.jar", "-sources.jar")) for p in (normal, testlab)):
        raise ValueError("Use reobfuscated JARs only")
    with zipfile.ZipFile(normal) as base, zipfile.ZipFile(testlab) as full:
        a, b = entries(base), entries(full)
        quest_leaves(base, full, root)
        meta, replacement = manifest(base), manifest(full)
        variant = "miaokatze-testlab-variant"
        if variant in meta or replacement.pop(variant, None) != "replacement" or meta != replacement:
            raise ValueError("Unmatched production/replacement manifests")
        commit, dirty = meta.get("miaokatze-source-commit", ""), meta.get("miaokatze-source-dirty")
        if not re.fullmatch("[0-9a-f]{40}", commit) or (expected_commit and commit != expected_commit):
            raise ValueError("Missing or unexpected source commit")
        if dirty not in ("true", "false") or (release and dirty != "false"):
            raise ValueError("Missing or unacceptable source dirty flag")
        mods = json.loads(base.read("mcmod.info"))["modList"]
        if len(mods) != 1 or mods[0]["modid"] != "gtsr" or not mods[0]["version"]:
            raise ValueError("Expected one versioned GTSR mod")
        providers = full.read(SERVICE).decode("utf-8").split()
        if providers != [PROVIDER]:
            raise ValueError("Invalid Testlab provider")
        runtime, lab = class_inventory(root, "main"), class_inventory(root, "testlab")
        runtime.update({MOD + "Tags.class", MOD + "main/GTSteamReborn.class", SPI.replace(".", "/") + ".class"})
        lab.add(PROVIDER.replace(".", "/") + ".class")
        prod, all_classes = ({n for n in names if n.endswith(".class")} for names in (a, b))
        leaks = {n for n in a if n == SERVICE or FORBIDDEN.search(n)
                 or (n in prod and n not in GAMEPLAY_PROBES and TEST_CLASS.search(n))}
        changed = []
        for name in sorted(a - {MANIFEST}):
            data = base.read(name)
            if name in prod and TEST_LINK.search(data):
                leaks.add(name)
            if name in b and data != full.read(name):
                changed.append(name)
        for name in b - a - {SERVICE}:
            full.read(name)  # verify CRC on replacement-only entries as well
        errors = {
            "leaks": sorted(leaks | (prod & lab)),
            "missingNormal": sorted(runtime - prod),
            "unexpectedNormal": sorted(prod - runtime),
            "missingTestlab": sorted((a | lab) - b),
            "unexpectedTestlab": sorted(b - a - lab - {SERVICE}),
            "changed": changed,
        }
        if release:
            # A TestLab replacement is loaded on Linux too. Parity alone cannot catch a
            # client event descriptor in a class that exists only in the replacement.
            errors["clientReferences"] = [
                {"jar": jar.name, "path": item.path, "rule": item.rule, "message": item.message}
                for jar in (normal, testlab)
                for item in verify_jar_client_boundaries(jar)
            ]
        return {
            "status": "FAIL" if any(errors.values()) else "PASS",
            "version": mods[0]["version"], "sourceCommit": commit, "sourceDirty": dirty == "true",
            "normalSha256": hashlib.sha256(normal.read_bytes()).hexdigest(),
            "testlabSha256": hashlib.sha256(testlab.read_bytes()).hexdigest(),
            "normalClasses": len(prod), "testlabClasses": len(all_classes),
            "sharedClasses": len(prod & all_classes), "differentClasses": len(prod.intersection(changed)),
            **errors,
        }


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--normal", required=True, type=Path)
    parser.add_argument("--testlab", required=True, type=Path)
    parser.add_argument("--expected-commit")
    parser.add_argument("--release", action="store_true", help="Require clean source and scan both JARs for client references")
    try:
        result = verify(**vars(parser.parse_args(argv)))
    except (OSError, ValueError, KeyError, TypeError, RuntimeError, zipfile.BadZipFile, zlib.error) as exc:
        result = {"status": "FAIL", "error": str(exc)}
    print(json.dumps(result, ensure_ascii=False))
    return 0 if result["status"] == "PASS" else 1


if __name__ == "__main__":
    raise SystemExit(main())
