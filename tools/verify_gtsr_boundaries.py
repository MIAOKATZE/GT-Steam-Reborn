#!/usr/bin/env python3
"""Executable architecture, dependency, and copy-hygiene verifier for GT-Steam-Reborn (GTSR)."""
from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re
import subprocess
import sys

REQUIRED_LEGAL_FILES = (
    "LICENSE",
    "AGPL-ADDITIONAL-TERMS.md",
    "AGPL-ADDITIONAL-TERMS.zh-CN.md",
    "ASSET-LICENSE.md",
    "ASSET-LICENSE.zh-CN.md",
    "NOTICE.md",
    "NOTICE.zh-CN.md",
    "LICENSES/CC-BY-NC-ND-4.0.txt",
    "src/main/resources/assets/gtsr/models/weapons/SOURCE_ASSET_LICENSE.txt",
    "src/main/resources/assets/gtsr/models/weapons/SOURCE_LICENSE.txt",
    "src/main/resources/assets/gtsr/sounds/CREDITS.txt",
)

README_CORE_VER_RE = re.compile(r"(?:\[MIAOKATZE Core\]\([^)]+\)\s*\|\s*|MIAOKATZE Core\s+|Core\s+)(\d+\.\d+\.\d+)")

# Java and Gradle both use C-style comments, quoted strings and triple-quoted blocks.
NON_CODE_RE = re.compile(
    r"""//[^\r\n]*|/\*.*?\*/|(?P<quote>"{3}|'{3}|["'])(?P<value>(?:\\.|(?!(?P=quote))[^\\])*)(?P=quote)""",
    re.DOTALL,
)
CLIENT_REFERENCE_RE = re.compile(r"(?<![\w$.])((?:net\.minecraft\.client|org\.lwjgl)\.)")
OPTIONAL_MODULE_RE = re.compile(
    r"thaumcraft:Thaumcraft|com\.github\.GTNewHorizons:(?:Botania|Angelica|waila|BetterQuesting|Postea)"
)
PUBLISHED_CONFIG = r"(?:api|implementation|compileOnlyApi|runtimeOnly|compile|runtime|shadowImplementation)"
GRADLE_TOKEN_RE = re.compile(
    NON_CODE_RE.pattern + r"|\$/.*?/\$|(?<=[=(:,\[~])\s*/(?![/*])(?:\\.|[^/\\])*/", re.DOTALL
)
GRADLE_ARG = r'(?:\w+\s*:\s*)?(?:"[^"]*"|[\w.]+(?:\s*\([^()]*\))?)'
# Inspect the arguments without consuming a subsequent configuration name.
PUBLISHED_CALL_RE = re.compile(
    rf'\b(?:{PUBLISHED_CONFIG}\b(?:\s*\(\s*|[ \t]+)|add\s*\(?\s*"{PUBLISHED_CONFIG}"\s*,\s*)'
    rf'(?=(?:\[\s*)?(?P<args>{GRADLE_ARG}(?:\s*,\s*{GRADLE_ARG})*))'
)


def _gradle_token(match: re.Match[str]) -> str:
    """Keep literal group and module names, never treat the contents of a string as Gradle code."""
    value = match["value"]
    if value is None:
        return " "
    module = re.fullmatch(r"([\w.-]+(?::[\w.-]+)?)(?::.*)?", value)
    return f'"{module[1]}"' if module else '""'


def _optional_pom_leak(source: str) -> str | None:
    for call in PUBLISHED_CALL_RE.finditer(GRADLE_TOKEN_RE.sub(_gradle_token, source)):
        args = call["args"]
        fields = dict(re.findall(r'(\w+)\s*:\s*"([^"]*)"', args))
        if fields:
            modules = [f"{fields.get('group', '')}:{fields.get('name', '')}"]
        else:
            modules = re.findall(r'"([^"]+)"', args)
        if any(OPTIONAL_MODULE_RE.fullmatch(module) for module in modules):
            return (call[0] + args).strip()
    return None


@dataclass(frozen=True)
class GtsrFinding:
    rule: str
    path: str
    message: str


def verify_gtsr_repo(repo: Path) -> list[GtsrFinding]:
    repo = repo.resolve()
    findings: list[GtsrFinding] = []

    props_file = repo / "gradle.properties"
    if not props_file.is_file():
        findings.append(GtsrFinding("gradle.missing_properties", "gradle.properties", "Missing gradle.properties"))
    else:
        props = props_file.read_text(encoding="utf-8", errors="replace")
        if not re.search(r"^\s*RELEASE_VERSION\s*=\s*\S+", props, re.MULTILINE):
            findings.append(GtsrFinding("gradle.missing_release_version", "gradle.properties", "RELEASE_VERSION missing"))
        if not re.search(r"^\s*modId\s*=\s*gtsr\b", props, re.MULTILINE):
            findings.append(GtsrFinding("gradle.wrong_mod_id", "gradle.properties", "modId must be gtsr"))

    deps_file = repo / "dependencies.gradle"
    core_ver = ""
    if not deps_file.is_file():
        findings.append(GtsrFinding("deps.missing_file", "dependencies.gradle", "Missing dependencies.gradle"))
    else:
        deps = deps_file.read_text(encoding="utf-8", errors="replace")
        m_core = re.search(r'miaokatzeCoreVersion"\)\.getOrElse\("([^"]+)"\)', deps)
        if not m_core:
            findings.append(GtsrFinding("deps.missing_core_default", "dependencies.gradle", "miaokatzeCoreVersion default missing"))
        else:
            core_ver = m_core.group(1)
        m_bad = _optional_pom_leak(deps)
        if m_bad:
            findings.append(GtsrFinding("deps.optional_pom_leak", "dependencies.gradle", f"Optional mod must stay compileOnly: {m_bad}"))

    mod_java_rel = "src/main/java/com/miaokatze/gtsr/main/GTSteamReborn.java"
    mod_java = repo / mod_java_rel
    if not mod_java.is_file():
        findings.append(GtsrFinding("mod_annotation.missing_mod_file", mod_java_rel, "Missing GTSteamReborn.java"))
    else:
        mod_src = mod_java.read_text(encoding="utf-8", errors="replace")
        m_dep = re.search(r"required-after:miaokatzecore@\[([^,\]]+),", mod_src)
        if not m_dep:
            findings.append(
                GtsrFinding(
                    "mod_annotation.missing_core_dep",
                    mod_java_rel,
                    "@Mod dependencies missing required-after:miaokatzecore@[X,)",
                )
            )
        elif core_ver and m_dep.group(1) != core_ver:
            findings.append(GtsrFinding("mod_annotation.core_version_drift", mod_java_rel, f"@Mod min '{m_dep.group(1)}' != dependencies.gradle '{core_ver}'"))

    if core_ver:
        readme = repo / "README.md"
        if readme.is_file():
            r_text = readme.read_text(encoding="utf-8", errors="replace")
            rm_vers = README_CORE_VER_RE.findall(r_text)
            if not rm_vers:
                findings.append(GtsrFinding("readme.missing_core_version", "README.md", "README.md missing MIAOKATZE Core version reference"))
            else:
                for ver in sorted(set(rm_vers)):
                    if ver != core_ver:
                        findings.append(
                            GtsrFinding(
                                "readme.core_version_drift",
                                "README.md",
                                f"README.md states MIAOKATZE Core {ver}, but dependencies.gradle defaults to {core_ver}",
                            )
                        )

    for rel in REQUIRED_LEGAL_FILES:
        if not (repo / rel).is_file():
            findings.append(GtsrFinding("legal.missing_file", rel, f"Required legal/credit file missing: {rel}"))

    api_dir = repo / "src/main/java/com/miaokatze/gtsr/api"
    if api_dir.is_dir():
        for fp in sorted(api_dir.rglob("*.java")):
            src = fp.read_text(encoding="utf-8", errors="replace")
            code = re.sub(r"\s*\.\s*", ".", NON_CODE_RE.sub(" ", src))
            m_cli = CLIENT_REFERENCE_RE.search(code)
            if m_cli:
                findings.append(GtsrFinding("api.client_import", fp.relative_to(repo).as_posix(), f"Public api class references client/GL: {m_cli.group(1)}"))

    return findings


def _find_codegt_tools(repo: Path) -> Path | None:
    for parent in repo.parents:
        if (parent / "tools" / "mod_lint.py").is_file():
            return parent / "tools"
    return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Verify GTSR boundaries and copy hygiene")
    parser.add_argument("--repo", default=str(Path(__file__).resolve().parents[1]))
    parser.add_argument("--with-mod-lint", action="store_true")
    args = parser.parse_args(argv)

    repo = Path(args.repo).resolve()
    findings = verify_gtsr_repo(repo)
    if findings:
        for f in findings:
            print(f"[ERROR] {f.rule} {f.path}: {f.message}", file=sys.stderr)
        return 1

    if args.with_mod_lint:
        tools_dir = _find_codegt_tools(repo)
        if tools_dir is None:
            print("[ERROR] --with-mod-lint requested, but sibling CodeGT tools/mod_lint.py was not found", file=sys.stderr)
            return 2
        py = sys.executable
        rc = subprocess.run([py, "-B", "-X", "utf8", str(tools_dir / "mod_lint.py"), "--repo", str(repo), "--check-lang-copy", "--check-api-no-client"]).returncode
        if rc != 0:
            return rc
        bq_root = repo / "src/main/resources/assets/gtsr/bqquests"
        bqs = sorted(
            [
                *(bq_root / "Quests").rglob("*.json"),
                *(bq_root / "QuestLines").rglob("QuestLine.json"),
            ]
        )
        tooltips = sorted((repo / "src/main/resources/assets/gtsr/tooltip").glob("*.json"))
        if bqs or tooltips:
            copy_lint = tools_dir / "player_copy_lint.py"
            if not copy_lint.is_file():
                print("[ERROR] --with-mod-lint requested, but sibling CodeGT tools/player_copy_lint.py was not found", file=sys.stderr)
                return 2
            if bqs:
                rc = subprocess.run([py, "-B", "-X", "utf8", str(copy_lint), "--carrier", "bq", *[str(q) for q in bqs]]).returncode
                if rc != 0:
                    return rc
            if tooltips:
                rc = subprocess.run([py, "-B", "-X", "utf8", str(copy_lint), "--carrier", "ui", *[str(t) for t in tooltips]]).returncode
                if rc != 0:
                    return rc
    print("GTSR_BOUNDARIES_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
