"""Run a detached Crust Matter Aggregator regression on GTNH 2.9.2 / GT .277.

Use the dev (MCP) build of the product and a classpath export from the same platform.
The optional source argument compiles just the working controller on top of that product.
The legacy input must be a dev JAR from v2.2.14.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[2]
FIXTURES = Path(__file__).resolve().parent
GT_NAME = "GT5-Unofficial-5.09.54.277-dev.jar"
TEST = "AggregatorNativeRegression"
CONTROLLER = "com/miaokatze/gtsr/common/machine/MTECrustMatterAggregator"
PINNED_MODS = {
    "GT5-Unofficial-": GT_NAME,
    "GTNHLib-": "GTNHLib-0.11.58-dev.jar",
    "Applied-Energistics-2-Unofficial-": "Applied-Energistics-2-Unofficial-rv3-beta-1104-GTNH-dev.jar",
    "ModularUI-": "ModularUI-1.3.4-dev.jar",
    "ModularUI2-": "ModularUI2-2.3.97-1.7.10-dev.jar",
    "StructureLib-": "StructureLib-1.4.47-dev.jar",
    "NotEnoughItems-": "NotEnoughItems-2.8.176-GTNH-dev.jar",
    "waila-": "waila-1.19.36-dev.jar",
}


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_classpath(path):
    raw = path.read_text(encoding="utf-8-sig").strip()
    entries = json.loads(raw) if raw.startswith("[") else raw.split(os.pathsep)
    dependencies = list(dict.fromkeys(Path(entry).resolve() for entry in entries))
    dependencies = [entry for entry in dependencies if entry.is_file() and entry.suffix == ".jar"
                    and not entry.name.startswith(("gtsr-", "miaokatzecore-", "jabel-javac-plugin"))
                    and all(not entry.name.startswith(prefix) or entry.name == name
                            for prefix, name in PINNED_MODS.items())]
    for name in PINNED_MODS.values():
        if sum(entry.name == name for entry in dependencies) != 1:
            raise ValueError(f"Classpath requires exactly one {name}")
    return dependencies


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath", type=Path, required=True)
    parser.add_argument("--product", type=Path, required=True)
    parser.add_argument("--legacy", type=Path, required=True)
    parser.add_argument("--core", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--java-home", type=Path)
    parser.add_argument("--controller-source", type=Path)
    args = parser.parse_args()
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    fixture_classes = out / "fixture-classes"
    controller_classes = out / "controller-classes"
    empty_sources = out / "empty-sources"
    for directory in (fixture_classes, controller_classes, empty_sources):
        directory.mkdir(exist_ok=True)
    dependencies = read_classpath(args.classpath)
    native = [args.core.resolve(), ROOT / "build/classes/java/patchedMc", ROOT / "build/resources/patchedMc",
              *dependencies]
    legacy = args.legacy.resolve()
    product = args.product.resolve()
    gt = next(path for path in dependencies if path.name == GT_NAME)
    sources = [FIXTURES / "Issue37RegistrationRegression.java", FIXTURES / f"{TEST}.java"]
    receipt = {
        "result": "FAIL",
        "gt": str(gt),
        "gtSha256": sha256(gt),
        "product": str(product),
        "productSha256": sha256(product),
        "legacy": str(legacy),
        "legacySha256": sha256(legacy),
        "coreSha256": sha256(args.core),
        "boundary": "Native GT runMachine, controller serialization, dimension items, drop tables and physical hatch "
                    "transactions. Detached GTMockWorld, provided registries and assembled hatch lists. No server "
                    "startup, world structure formation or live AE grid.",
        "sources": {path.name: sha256(path) for path in [*sources, Path(__file__)]},
        "commands": [],
    }
    controller_overlay = []

    def run(label, program, arguments, cwd=out):
        executable = str(args.java_home / "bin" / (program + (".exe" if os.name == "nt" else ""))) if args.java_home else program
        argfile = out / f"{label}.args"
        argfile.write_text("\n".join(f'"{str(arg).replace(chr(92), "/")}"' for arg in arguments), encoding="utf-8")
        result = subprocess.run([executable, "@" + str(argfile)], cwd=cwd, capture_output=True, timeout=120)
        stdout = result.stdout.decode("utf-8", errors="replace")
        stderr = result.stderr.decode("utf-8", errors="replace")
        (out / f"{label}.log").write_text(stdout + stderr, encoding="utf-8")
        receipt["commands"].append({"name": label, "exitCode": result.returncode,
                                    "checks": [line.split("RESULT ", 1)[1] for line in stdout.splitlines()
                                               if "RESULT " in line]})
        print(f"{label} {'PASS' if result.returncode == 0 else 'FAIL'}")
        if result.returncode:
            print((stdout + stderr)[-6500:])
        return result.returncode

    def compile_java(label, classes, classpath, java_sources):
        return run(label, "javac", ["-encoding", "UTF-8", "-proc:none", "-sourcepath", empty_sources,
                                     "-cp", os.pathsep.join(map(str, classpath)), "-d", classes, *java_sources])

    def probe(label, classpath):
        isolated_home = out / label
        isolated_home.mkdir(exist_ok=True)
        return run(label, "java", ["-Xmx768m", "-Dfile.encoding=UTF-8", "-Djava.awt.headless=true",
                                    f"-Dgtsr.aggregator.fixture={label}", f"-Dgtsr.aggregator.receiptDir={out}",
                                    "-cp", os.pathsep.join(map(str, classpath)), TEST], isolated_home)

    def execute():
        if args.controller_source:
            source = args.controller_source.resolve()
            receipt["sources"][source.name] = sha256(source)
            if compile_java("controller", controller_classes, [product, *native], [source]):
                return 1
            controller_overlay.append(controller_classes)
            receipt["controllerSha256"] = sha256(controller_classes / f"{CONTROLLER}.class")
        if compile_java("fixture", fixture_classes, [*controller_overlay, product, *native], sources):
            return 1
        if probe("legacy", [fixture_classes, legacy, *native]):
            return 1
        return probe("candidate", [fixture_classes, *controller_overlay, product, *native])

    try:
        code = execute()
        if code == 0:
            receipt["result"] = "PASS"
        return code
    finally:
        (out / "receipt.json").write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    raise SystemExit(main())
