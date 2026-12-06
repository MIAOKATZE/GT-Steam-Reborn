"""Run detached GTNH 2.9.2 regression checks for three steam machines.

Pass the classpath of a native Gradle contract and a GTSR dev JAR. Use
--use-jar-classes to test production classes directly from the supplied JAR.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[2]
TESTS = Path(__file__).resolve().parent
SOURCE = ROOT / "src/main/java/com/miaokatze/gtsr"
GT_NAME = "GT5-Unofficial-5.09.54.277-dev.jar"
GT_SHA256 = "88a0ac96a01e11fa04f738784722ecf27d4c72488973ff41eeb1399a167801e7"
PRODUCTION_SOURCES = [
    SOURCE / relative
    for relative in (
        "common/machine/MTEAirCompressor.java",
        "common/machine/MTEVeinSteamPyrolyzer.java",
        "common/machine/tcds/MTEThermoChemicalDenseSteamGenerator.java",
        "common/dimension/prosperity/air/ProsperityAirLookup.java",
        "common/dimension/prosperity/air/ProsperityAirAudit.java",
        "loader/recipes/ProcessingMachineRecipes.java",
        "loader/recipes/ProsperityAirCompressorRecipes.java",
        "common/terminal/TcdsTerminalData.java",
        "common/gui/MTEThermoChemicalDenseSteamGeneratorGui.java",
        "common/gui/mui2/TcdsTerminalPanel.java",
        "client/gui/terminal/GuiTcdsTerminalScreen.java",
    )
]
FIXTURE_SOURCES = [TESTS / "Issue37RegistrationRegression.java", TESTS / "ThermalMachineBalanceContract.java"]


def sha256(file):
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath", type=Path, required=True)
    parser.add_argument("--base-jar", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--java-home", type=Path)
    parser.add_argument("--use-jar-classes", action="store_true",
                        help="Compile only test fixtures and run the production classes supplied in --base-jar")
    args = parser.parse_args()
    raw = args.classpath.read_text(encoding="utf-8-sig").strip()
    entries = json.loads(raw) if raw.startswith("[") else raw.split(os.pathsep)
    main_outputs = {ROOT / "build/classes/java/main", ROOT / "build/resources/main"}
    dependencies = [
        path
        for path in dict.fromkeys(Path(entry).resolve() for entry in entries)
        if path.exists() and path not in main_outputs and not path.name.startswith(("gtsr-", "jabel-"))
    ]
    gt = [path for path in dependencies if path.name.startswith("GT5-Unofficial-")]
    if len(gt) != 1 or gt[0].name != GT_NAME or sha256(gt[0]) != GT_SHA256:
        parser.error(f"Expected exactly the GTNH 2.9.2 development dependency {GT_NAME}")

    out = args.out.resolve()
    classes = out / ("fixture-classes" if args.use_jar_classes else "native-classes")
    classes.mkdir(parents=True, exist_ok=True)
    empty_sources = out / "empty-sources"
    empty_sources.mkdir(exist_ok=True)
    product = args.base_jar.resolve()
    production_sources = [] if args.use_jar_classes else PRODUCTION_SOURCES
    sources = [*production_sources, *FIXTURE_SOURCES]
    runtime = [product, classes] if args.use_jar_classes else [classes, product]
    classpath = os.pathsep.join(path.as_posix() for path in [*runtime, *dependencies])
    jar_assertion = [f"-Dgtsr.thermal.productionJar={product.as_posix()}"] if args.use_jar_classes else []
    receipt = {
        "result": "FAIL",
        "scope": "Detached native GT controller checks, tanks, recipe registry and terminal packet codec.",
        "gtVersion": "5.09.54.277",
        "gtSha256": GT_SHA256,
        "baseJar": str(product),
        "baseJarSha256": sha256(product),
        "productionClasses": "provided dev JAR" if args.use_jar_classes else "working tree overlay",
        "productionOverlaySources": [path.relative_to(ROOT).as_posix() for path in production_sources],
        "sourceSHA256": {
            path.relative_to(ROOT).as_posix(): sha256(path) for path in [*sources, Path(__file__).resolve()]
        },
        "commands": {},
    }

    def run(name, program, values):
        binary = args.java_home / "bin" / (program + (".exe" if os.name == "nt" else "")) if args.java_home else program
        argfile = out / f"native-{name}.args"
        argfile.write_text(
            "\n".join(f'"{value.as_posix() if isinstance(value, Path) else value}"' for value in values) + "\n",
            encoding="utf-8",
        )
        result = subprocess.run([str(binary), "@" + str(argfile)], cwd=out, capture_output=True, timeout=120)
        log = (result.stdout + result.stderr).decode("utf-8", errors="replace")
        (out / f"native-{name}.log").write_text(log, encoding="utf-8")
        results = [line for line in log.splitlines() if line.startswith(("SOURCE", "RESULT"))]
        receipt["commands"][name] = {"exitCode": result.returncode, "results": results}
        if result.returncode:
            print(log)
        else:
            print("\n".join(results))
        return result.returncode

    try:
        code = run(
            "compile", "javac",
            ["-encoding", "UTF-8", "-proc:none", "-sourcepath", empty_sources, "-cp", classpath, "-d", classes, *sources],
        )
        if code:
            return code
        code = run(
            "run", "java", ["-Xmx512m", "-Dfile.encoding=UTF-8", "-Djava.awt.headless=true",
                          *jar_assertion, "-cp", classpath, "ThermalMachineBalanceContract"]
        )
        receipt["result"] = "PASS" if code == 0 else "FAIL"
        return code
    finally:
        (out / "native-receipt.json").write_text(
            json.dumps(receipt, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )


if __name__ == "__main__":
    raise SystemExit(main())
