#!/usr/bin/env python3
"""Executable architecture, dependency, and copy-hygiene verifier for GT-Steam-Reborn (GTSR)."""
from __future__ import annotations

import argparse
from dataclasses import dataclass
import json
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

REQUIRED_LEGAL_FILES = (
    "LICENSE",
    "LICENSE-CC-BY-NC-ND.txt",
    "AGPL-ADDITIONAL-TERMS.md",
    "AGPL-ADDITIONAL-TERMS.zh-CN.md",
    "NOTICE.md",
    "NOTICE.zh-CN.md",
    "legal/asset-notice.md",
    "legal/asset-notice.zh-CN.md",
    "legal/asset-scope.json",
    "src/main/resources/assets/gtsr/textures/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/critical/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/liminal/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/remaster/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/workeffects/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/machinevisual/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/structures/COPYRIGHT.txt",
    "src/main/resources/assets/gtsr/models/weapons/SOURCE_ASSET_LICENSE.txt",
    "src/main/resources/assets/gtsr/models/weapons/SOURCE_LICENSE.txt",
    "src/main/resources/assets/gtsr/models/weapons/SOURCE_PORTS.md",
    "src/main/resources/assets/gtsr/sounds/CREDITS.txt",
)

README_CORE_VER_RE = re.compile(r"(?:\[MIAOKATZE Core\]\([^)]+\)\s*(?:\|\s*)?(?:\*\*)?|MIAOKATZE Core\s+|Core\s+)(\d+\.\d+\.\d+)")
AGENTS_MAX_BYTES = 1500
MTE_ID_REL = "src/main/java/com/miaokatze/gtsr/common/api/enums/MetaTileEntityID.java"
MTE_ENUM_CONST_RE = re.compile(r"\b([A-Z][A-Z0-9_]*)\s*\(\s*(-?\d+)\s*\)\s*[,;]")

# Java and Gradle both use C-style comments, quoted strings and triple-quoted blocks.
NON_CODE_RE = re.compile(
    r"""//[^\r\n]*|/\*.*?\*/|(?P<quote>"{3}|'{3}|["'])(?P<value>(?:\\.|(?!(?P=quote))[^\\])*)(?P=quote)""",
    re.DOTALL,
)
CLIENT_REFERENCE_RE = re.compile(r"(?<![\w$.])((?:net\.minecraft\.client|org\.lwjgl|com\.miaokatze\.miaokatzecore\.client)\.)")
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

    agents_file = repo / "AGENTS.md"
    if agents_file.is_file():
        agents_size = len(agents_file.read_bytes())
        if agents_size > AGENTS_MAX_BYTES:
            findings.append(
                GtsrFinding(
                    "agents.oversize",
                    "AGENTS.md",
                    f"AGENTS.md is {agents_size} bytes (must be <= {AGENTS_MAX_BYTES} bytes)",
                )
            )

    _verify_meta_tile_entity_ids(repo, findings)

    return findings


def _verify_meta_tile_entity_ids(repo: Path, findings: list[GtsrFinding]) -> None:
    mte_file = repo / MTE_ID_REL
    if not mte_file.is_file():
        return
    src = mte_file.read_text(encoding="utf-8", errors="replace")
    code = NON_CODE_RE.sub(" ", src)
    entries = [(name, int(val)) for name, val in MTE_ENUM_CONST_RE.findall(code)]
    seen_ids: dict[int, str] = {}

    if not re.search(
        r"\bif\s*\(\s*isRetiredController\s*\(\s*relative\s*\)\s*\)\s*\{?\s*throw\b", code
    ):
        findings.append(
            GtsrFinding(
                "mte_id.missing_controller_reservation",
                MTE_ID_REL,
                "MetaTileEntityID must reject retired controller IDs at construction",
            )
        )

    if not re.search(r"\bRETIRED_MINERAL_CENTER_RELATIVE\s*=\s*272\b", code) or not re.search(
        r"\brelative\s*==\s*RETIRED_MINERAL_CENTER_RELATIVE\b", code
    ):
        findings.append(
            GtsrFinding(
                "mte_id.missing_272_reservation",
                MTE_ID_REL,
                "MetaTileEntityID must reserve relative ID 272 via RETIRED_MINERAL_CENTER_RELATIVE guard",
            )
        )

    if (
        not re.search(r"\bRETIRED_CLUSTER_MIN_RELATIVE\s*=\s*351\b", code)
        or not re.search(r"\bRETIRED_CLUSTER_MAX_RELATIVE\s*=\s*364\b", code)
        or not re.search(
            r"\brelative\s*>=\s*RETIRED_CLUSTER_MIN_RELATIVE\s*&&\s*relative\s*<=\s*RETIRED_CLUSTER_MAX_RELATIVE\b",
            code,
        )
    ):
        findings.append(
            GtsrFinding(
                "mte_id.missing_cluster_tombstone",
                MTE_ID_REL,
                "MetaTileEntityID must permanently retire/disable relative IDs 351..364",
            )
        )

    if not re.search(r"\bMAX_ALLOWED_RELATIVE_EXCLUSIVE\s*=\s*365\b", code) or not re.search(
        r"\brelative\s*>=\s*MAX_ALLOWED_RELATIVE_EXCLUSIVE\b", code
    ):
        findings.append(
            GtsrFinding(
                "mte_id.missing_365_boundary",
                MTE_ID_REL,
                "MetaTileEntityID must block relative IDs >= 365 via MAX_ALLOWED_RELATIVE_EXCLUSIVE guard",
            )
        )

    for name, rel in entries:
        if rel in seen_ids:
            findings.append(
                GtsrFinding(
                    "mte_id.duplicate_id",
                    MTE_ID_REL,
                    f"MetaTileEntityID {name} reuses relative ID {rel} already assigned to {seen_ids[rel]}",
                )
            )
        else:
            seen_ids[rel] = name

        if 50 <= rel <= 52 or 100 <= rel <= 109 or 150 <= rel <= 155 or rel == 157 or 200 <= rel <= 203:
            findings.append(
                GtsrFinding(
                    "mte_id.retired_controller",
                    MTE_ID_REL,
                    f"MetaTileEntityID {name} reuses retired controller relative ID {rel}",
                )
            )
        elif rel == 272:
            findings.append(
                GtsrFinding(
                    "mte_id.occupied_272",
                    MTE_ID_REL,
                    f"MetaTileEntityID {name} occupies reserved legacy mineral center relative ID 272",
                )
            )
        elif 351 <= rel <= 364:
            findings.append(
                GtsrFinding(
                    "mte_id.occupied_tombstone",
                    MTE_ID_REL,
                    f"MetaTileEntityID {name} occupies permanently retired tombstone ID {rel} (351..364)",
                )
            )
        elif rel >= 365 or rel < 0:
            findings.append(
                GtsrFinding(
                    "mte_id.occupied_gt5u_boundary",
                    MTE_ID_REL,
                    f"MetaTileEntityID {name} occupies out-of-bounds relative ID {rel} (>= 365)",
                )
            )


PROJECT_PACKAGE_PREFIX = "com/miaokatze/gtsr/"
CLIENT_PACKAGE_PREFIX = "com/miaokatze/gtsr/client/"
CLIENT_PROXY_PREFIX = "com/miaokatze/gtsr/main/ClientProxy"
FORBIDDEN_CLIENT_PREFIXES = (
    "net/minecraft/client/",
    "org/lwjgl/",
    "cpw/mods/fml/client/",
    "net/minecraftforge/client/",
    "com/miaokatze/miaokatzecore/client/",
)
DESCRIPTOR_CLASS_RE = re.compile(r"L([A-Za-z0-9_$/]+);")


class _ByteReader:
    __slots__ = ("data", "pos")

    def __init__(self, data: bytes, pos: int = 0) -> None:
        self.data = data
        self.pos = pos

    def u1(self) -> int:
        val = self.data[self.pos]
        self.pos += 1
        return val

    def u2(self) -> int:
        val = struct.unpack_from(">H", self.data, self.pos)[0]
        self.pos += 2
        return val

    def u4(self) -> int:
        val = struct.unpack_from(">I", self.data, self.pos)[0]
        self.pos += 4
        return val

    def skip(self, n: int) -> None:
        self.pos += n

    def read(self, n: int) -> bytes:
        out = self.data[self.pos : self.pos + n]
        self.pos += n
        return out


@dataclass(frozen=True)
class _ParsedMember:
    name: str
    descriptor: str
    side_only_client: bool
    stack_map_classes: tuple[str, ...] = ()
    catch_classes: tuple[str, ...] = ()
    insn_classes: tuple[str, ...] = ()
    bootstrap_indices: tuple[int, ...] = ()


@dataclass(frozen=True)
class _ParsedClass:
    internal_name: str
    super_name: str | None
    interfaces: tuple[str, ...]
    side_only_client: bool
    fields: tuple[_ParsedMember, ...]
    methods: tuple[_ParsedMember, ...]
    bootstrap_classes: tuple[tuple[str, ...], ...] = ()


def _normalize_internal_class(name: str) -> str:
    if name.startswith("["):
        m = DESCRIPTOR_CLASS_RE.search(name)
        return m.group(1) if m else name
    return name


def _extract_descriptor_classes(descriptor: str) -> list[str]:
    return DESCRIPTOR_CLASS_RE.findall(descriptor)


def _cp_utf8(cp: list[object], index: int) -> str:
    if 0 < index < len(cp):
        entry = cp[index]
        if isinstance(entry, tuple) and entry[0] == 1:
            return entry[1]
    return ""


def _cp_class(cp: list[object], index: int) -> str | None:
    if 0 < index < len(cp):
        entry = cp[index]
        if isinstance(entry, tuple) and entry[0] == 7:
            name = _cp_utf8(cp, entry[1])
            return _normalize_internal_class(name) if name else None
    return None


def _read_element_value(r: _ByteReader, cp: list[object]) -> tuple[str, object]:
    tag = chr(r.u1())
    if tag in ("B", "C", "D", "F", "I", "J", "S", "Z", "s"):
        return (tag, r.u2())
    if tag == "e":
        type_name = _cp_utf8(cp, r.u2())
        const_name = _cp_utf8(cp, r.u2())
        return (tag, (type_name, const_name))
    if tag == "c":
        return (tag, r.u2())
    if tag == "@":
        return (tag, _read_annotation(r, cp))
    if tag == "[":
        count = r.u2()
        return (tag, [_read_element_value(r, cp) for _ in range(count)])
    raise ValueError(f"Unsupported annotation element_value tag: {tag!r}")


def _read_annotation(r: _ByteReader, cp: list[object]) -> tuple[str, dict[str, tuple[str, object]]]:
    type_desc = _cp_utf8(cp, r.u2())
    num_pairs = r.u2()
    pairs: dict[str, tuple[str, object]] = {}
    for _ in range(num_pairs):
        name = _cp_utf8(cp, r.u2())
        pairs[name] = _read_element_value(r, cp)
    return (type_desc, pairs)


def _has_side_only_client_annotation(attr_bytes: bytes, cp: list[object]) -> bool:
    r = _ByteReader(attr_bytes)
    num_annotations = r.u2()
    for _ in range(num_annotations):
        type_desc, pairs = _read_annotation(r, cp)
        if type_desc == "Lcpw/mods/fml/relauncher/SideOnly;":
            val = pairs.get("value")
            if val and val[0] == "e" and val[1] == ("Lcpw/mods/fml/relauncher/Side;", "CLIENT"):
                return True
    return False


def _read_verification_type(r: _ByteReader, cp: list[object], out: list[str]) -> None:
    tag = r.u1()
    if tag <= 6:
        return
    if tag == 7:
        cls = _cp_class(cp, r.u2())
        if cls:
            out.append(cls)
    elif tag == 8:
        r.skip(2)
    else:
        raise ValueError(f"Unsupported StackMapTable verification_type_info tag: {tag}")


def _parse_stack_map_table(attr_bytes: bytes, cp: list[object]) -> list[str]:
    r = _ByteReader(attr_bytes)
    num_entries = r.u2()
    classes: list[str] = []
    for _ in range(num_entries):
        frame_type = r.u1()
        if frame_type <= 63:
            continue
        if frame_type <= 127:
            _read_verification_type(r, cp, classes)
        elif frame_type == 247:
            r.skip(2)
            _read_verification_type(r, cp, classes)
        elif 248 <= frame_type <= 251:
            r.skip(2)
        elif 252 <= frame_type <= 254:
            r.skip(2)
            for _ in range(frame_type - 251):
                _read_verification_type(r, cp, classes)
        elif frame_type == 255:
            r.skip(2)
            num_locals = r.u2()
            for _ in range(num_locals):
                _read_verification_type(r, cp, classes)
            num_stack = r.u2()
            for _ in range(num_stack):
                _read_verification_type(r, cp, classes)
        else:
            raise ValueError(f"Unsupported StackMapTable frame_type: {frame_type}")
    return classes


def _cp_ref_classes(cp: list[object], index: int) -> list[str]:
    if not (0 < index < len(cp)):
        return []
    entry = cp[index]
    if not isinstance(entry, tuple):
        return []
    tag = entry[0]
    if tag == 7:
        cls = _cp_class(cp, index)
        return [cls] if cls else []
    if tag in (9, 10, 11):
        out: list[str] = []
        cls = _cp_class(cp, entry[1])
        if cls:
            out.append(cls)
        nat = cp[entry[2]] if 0 < entry[2] < len(cp) else None
        if isinstance(nat, tuple) and nat[0] == 12:
            out.extend(_extract_descriptor_classes(_cp_utf8(cp, nat[2])))
        return out
    if tag == 15:
        return _cp_ref_classes(cp, entry[2])
    if tag == 16:
        return _extract_descriptor_classes(_cp_utf8(cp, entry[1]))
    return []


def _scan_bytecode_instructions(code: bytes, cp: list[object]) -> tuple[list[str], list[int]]:
    """Walk JVM bytecode instructions to collect referenced classes and invokedynamic BSM indices."""
    classes: list[str] = []
    bsm_indices: list[int] = []
    pc = 0
    n = len(code)
    while pc < n:
        op = code[pc]
        if op == 0x12:  # ldc
            if pc + 1 < n:
                classes.extend(_cp_ref_classes(cp, code[pc + 1]))
            pc += 2
        elif op in (0x13, 0x14, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6, 0xB7, 0xB8, 0xBB, 0xBD, 0xC0, 0xC1):
            # ldc_w, ldc2_w, get/putstatic, get/putfield, invokevirtual/special/static, new, anewarray, checkcast, instanceof
            if pc + 2 < n:
                idx = struct.unpack_from(">H", code, pc + 1)[0]
                classes.extend(_cp_ref_classes(cp, idx))
            pc += 3
        elif op == 0xB9:  # invokeinterface
            if pc + 2 < n:
                idx = struct.unpack_from(">H", code, pc + 1)[0]
                classes.extend(_cp_ref_classes(cp, idx))
            pc += 5
        elif op == 0xBA:  # invokedynamic
            if pc + 2 < n:
                idx = struct.unpack_from(">H", code, pc + 1)[0]
                if 0 < idx < len(cp) and isinstance(cp[idx], tuple) and cp[idx][0] == 18:
                    bsm_indices.append(cp[idx][1])
                    nat = cp[cp[idx][2]] if 0 < cp[idx][2] < len(cp) else None
                    if isinstance(nat, tuple) and nat[0] == 12:
                        classes.extend(_extract_descriptor_classes(_cp_utf8(cp, nat[2])))
            pc += 5
        elif op == 0xC5:  # multianewarray
            if pc + 2 < n:
                idx = struct.unpack_from(">H", code, pc + 1)[0]
                classes.extend(_cp_ref_classes(cp, idx))
            pc += 4
        elif op == 0xAA:  # tableswitch
            pad = (4 - ((pc + 1) % 4)) % 4
            base = pc + 1 + pad
            if base + 12 <= n:
                _, low, high = struct.unpack_from(">iii", code, base)
                pc = base + 12 + 4 * max(0, high - low + 1)
            else:
                break
        elif op == 0xAB:  # lookupswitch
            pad = (4 - ((pc + 1) % 4)) % 4
            base = pc + 1 + pad
            if base + 8 <= n:
                _, npairs = struct.unpack_from(">ii", code, base)
                pc = base + 8 + 8 * max(0, npairs)
            else:
                break
        elif op == 0xC4:  # wide
            if pc + 1 < n and code[pc + 1] == 0x84:  # wide iinc
                pc += 6
            else:
                pc += 4
        elif op in (0x10, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC):
            pc += 2
        elif op in (
            0x11, 0x84, 0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E, 0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4, 0xA5, 0xA6,
            0xA7, 0xA8, 0xC6, 0xC7,
        ):
            pc += 3
        elif op in (0xC8, 0xC9):  # goto_w, jsr_w
            pc += 5
        else:
            pc += 1
    return (classes, bsm_indices)


def _parse_bootstrap_methods(attr_bytes: bytes, cp: list[object]) -> tuple[tuple[str, ...], ...]:
    r = _ByteReader(attr_bytes)
    num_bsm = r.u2()
    out: list[tuple[str, ...]] = []
    for _ in range(num_bsm):
        bsm_ref = r.u2()
        num_args = r.u2()
        classes = list(_cp_ref_classes(cp, bsm_ref))
        for _ in range(num_args):
            classes.extend(_cp_ref_classes(cp, r.u2()))
        out.append(tuple(dict.fromkeys(classes)))
    return tuple(out)


def _parse_code_attribute(
    attr_bytes: bytes, cp: list[object]
) -> tuple[tuple[str, ...], tuple[str, ...], tuple[str, ...], tuple[int, ...]]:
    r = _ByteReader(attr_bytes)
    r.skip(4)  # max_stack, max_locals
    code_len = r.u4()
    code_bytes = r.read(code_len)
    insn_classes, bsm_indices = _scan_bytecode_instructions(code_bytes, cp)
    exc_len = r.u2()
    catch_classes: list[str] = []
    for _ in range(exc_len):
        r.skip(6)  # start_pc, end_pc, handler_pc
        catch_type = r.u2()
        if catch_type != 0:
            cls = _cp_class(cp, catch_type)
            if cls:
                catch_classes.append(cls)
    attrs_count = r.u2()
    stack_map_classes: list[str] = []
    for _ in range(attrs_count):
        attr_name = _cp_utf8(cp, r.u2())
        attr_len = r.u4()
        sub_bytes = r.read(attr_len)
        if attr_name == "StackMapTable":
            stack_map_classes.extend(_parse_stack_map_table(sub_bytes, cp))
    return (
        tuple(dict.fromkeys(stack_map_classes)),
        tuple(dict.fromkeys(catch_classes)),
        tuple(dict.fromkeys(insn_classes)),
        tuple(dict.fromkeys(bsm_indices)),
    )


def _parse_class_bytes(data: bytes) -> _ParsedClass:
    r = _ByteReader(data)
    if r.u4() != 0xCAFEBABE:
        raise ValueError("Invalid JVM class magic")
    r.skip(4)  # minor_version, major_version
    cp_count = r.u2()
    cp: list[object] = [None] * cp_count
    idx = 1
    while idx < cp_count:
        tag = r.u1()
        if tag == 1:
            length = r.u2()
            cp[idx] = (1, r.read(length).decode("utf-8", errors="replace"))
        elif tag in (3, 4):
            r.skip(4)
            cp[idx] = (tag,)
        elif tag in (5, 6):
            r.skip(8)
            cp[idx] = (tag,)
            idx += 2
            continue
        elif tag in (7, 8, 16, 19, 20):
            cp[idx] = (tag, r.u2())
        elif tag in (9, 10, 11, 12, 17, 18):
            cp[idx] = (tag, r.u2(), r.u2())
        elif tag == 15:
            cp[idx] = (tag, r.u1(), r.u2())
        else:
            raise ValueError(f"Unsupported constant pool tag: {tag}")
        idx += 1

    r.skip(2)  # access_flags
    this_class = _cp_class(cp, r.u2()) or ""
    super_idx = r.u2()
    super_name = _cp_class(cp, super_idx) if super_idx != 0 else None
    iface_count = r.u2()
    interfaces = tuple(
        cls for cls in (_cp_class(cp, r.u2()) for _ in range(iface_count)) if cls
    )

    fields: list[_ParsedMember] = []
    field_count = r.u2()
    for _ in range(field_count):
        r.skip(2)  # access_flags
        f_name = _cp_utf8(cp, r.u2())
        f_desc = _cp_utf8(cp, r.u2())
        attr_count = r.u2()
        f_side_client = False
        for _ in range(attr_count):
            a_name = _cp_utf8(cp, r.u2())
            a_bytes = r.read(r.u4())
            if a_name == "RuntimeVisibleAnnotations" and _has_side_only_client_annotation(a_bytes, cp):
                f_side_client = True
        fields.append(_ParsedMember(f_name, f_desc, f_side_client))

    methods: list[_ParsedMember] = []
    method_count = r.u2()
    for _ in range(method_count):
        r.skip(2)  # access_flags
        m_name = _cp_utf8(cp, r.u2())
        m_desc = _cp_utf8(cp, r.u2())
        attr_count = r.u2()
        m_side_client = False
        sm_classes: tuple[str, ...] = ()
        catch_classes: tuple[str, ...] = ()
        insn_classes: tuple[str, ...] = ()
        bsm_indices: tuple[int, ...] = ()
        for _ in range(attr_count):
            a_name = _cp_utf8(cp, r.u2())
            a_bytes = r.read(r.u4())
            if a_name == "RuntimeVisibleAnnotations" and _has_side_only_client_annotation(a_bytes, cp):
                m_side_client = True
            elif a_name == "Code":
                sm_classes, catch_classes, insn_classes, bsm_indices = _parse_code_attribute(a_bytes, cp)
        methods.append(
            _ParsedMember(m_name, m_desc, m_side_client, sm_classes, catch_classes, insn_classes, bsm_indices)
        )

    cls_side_client = False
    bootstrap_classes: tuple[tuple[str, ...], ...] = ()
    cls_attr_count = r.u2()
    for _ in range(cls_attr_count):
        a_name = _cp_utf8(cp, r.u2())
        a_bytes = r.read(r.u4())
        if a_name == "RuntimeVisibleAnnotations" and _has_side_only_client_annotation(a_bytes, cp):
            cls_side_client = True
        elif a_name == "BootstrapMethods":
            bootstrap_classes = _parse_bootstrap_methods(a_bytes, cp)

    return _ParsedClass(
        internal_name=this_class,
        super_name=super_name,
        interfaces=interfaces,
        side_only_client=cls_side_client,
        fields=tuple(fields),
        methods=tuple(methods),
        bootstrap_classes=bootstrap_classes,
    )


def _load_mixins_from_jar(zf: zipfile.ZipFile) -> tuple[set[str], set[str]]:
    client_mixins: set[str] = set()
    common_mixins: set[str] = set()
    for name in zf.namelist():
        if not (name.startswith("mixins.") and name.endswith(".json")):
            continue
        try:
            cfg = json.loads(zf.read(name).decode("utf-8", errors="replace"))
        except (ValueError, KeyError):
            continue
        pkg = str(cfg.get("package", "")).replace(".", "/").strip("/")
        for entry in cfg.get("client", []) or []:
            rel = str(entry).replace(".", "/")
            full = f"{pkg}/{rel}" if pkg else rel
            client_mixins.add(full)
        for entry in cfg.get("mixins", []) or []:
            rel = str(entry).replace(".", "/")
            full = f"{pkg}/{rel}" if pkg else rel
            common_mixins.add(full)
    return (client_mixins, common_mixins)


def _is_exempt_client_class(internal_name: str, parsed: _ParsedClass, client_mixins: set[str]) -> bool:
    if parsed.side_only_client:
        return True
    if internal_name.startswith(CLIENT_PACKAGE_PREFIX):
        return True
    if internal_name == CLIENT_PROXY_PREFIX or internal_name.startswith(CLIENT_PROXY_PREFIX + "$"):
        return True
    top_level = internal_name.split("$", 1)[0]
    if top_level in client_mixins:
        return True
    return False


def _is_forbidden_client_target(target: str, side_only_client_project_classes: set[str]) -> bool:
    if target.startswith(FORBIDDEN_CLIENT_PREFIXES):
        return True
    return target in side_only_client_project_classes


def verify_jar_client_boundaries(jar_path: Path) -> list[GtsrFinding]:
    """Scan built JAR bytecode for dedicated-server client class leaks."""
    jar_path = jar_path.resolve()
    if not jar_path.is_file():
        return [GtsrFinding("bytecode.missing_jar", str(jar_path), f"JAR file not found: {jar_path}")]

    findings: list[GtsrFinding] = []
    parsed_classes: dict[str, _ParsedClass] = {}
    with zipfile.ZipFile(jar_path, "r") as zf:
        client_mixins, common_mixins = _load_mixins_from_jar(zf)
        for entry in sorted(zf.namelist()):
            if not entry.endswith(".class") or not entry.startswith(PROJECT_PACKAGE_PREFIX):
                continue
            try:
                parsed = _parse_class_bytes(zf.read(entry))
            except Exception as exc:
                findings.append(
                    GtsrFinding("bytecode.parse_error", entry, f"Failed to parse class bytecode: {exc}")
                )
                continue
            parsed_classes[parsed.internal_name] = parsed

    side_only_client_project_classes = {
        name for name, cls in parsed_classes.items() if cls.side_only_client
    }

    for internal_name in sorted(parsed_classes):
        cls = parsed_classes[internal_name]
        if _is_exempt_client_class(internal_name, cls, client_mixins):
            continue
        class_path = f"{internal_name}.class"

        if cls.super_name and _is_forbidden_client_target(cls.super_name, side_only_client_project_classes):
            findings.append(
                GtsrFinding(
                    "bytecode.client_superclass",
                    class_path,
                    f"Server-visible class extends client-only class {cls.super_name}",
                )
            )

        for iface in cls.interfaces:
            if _is_forbidden_client_target(iface, side_only_client_project_classes):
                findings.append(
                    GtsrFinding(
                        "bytecode.client_interface",
                        class_path,
                        f"Server-visible class implements client-only interface {iface}",
                    )
                )

        for field in cls.fields:
            if field.side_only_client:
                continue
            for target in sorted(set(_extract_descriptor_classes(field.descriptor))):
                if _is_forbidden_client_target(target, side_only_client_project_classes):
                    findings.append(
                        GtsrFinding(
                            "bytecode.client_field_descriptor",
                            class_path,
                            f"Field {field.name}:{field.descriptor} references client-only class {target}",
                        )
                    )

        for method in cls.methods:
            if method.side_only_client:
                continue
            for target in sorted(set(_extract_descriptor_classes(method.descriptor))):
                if _is_forbidden_client_target(target, side_only_client_project_classes):
                    findings.append(
                        GtsrFinding(
                            "bytecode.client_method_descriptor",
                            class_path,
                            f"Method {method.name}{method.descriptor} references client-only class {target}",
                        )
                    )
            for target in sorted(set(method.stack_map_classes)):
                if _is_forbidden_client_target(target, side_only_client_project_classes):
                    findings.append(
                        GtsrFinding(
                            "bytecode.client_stackmap",
                            class_path,
                            f"Method {method.name}{method.descriptor} StackMapTable references client-only class {target}",
                        )
                    )
            for target in sorted(set(method.catch_classes)):
                if _is_forbidden_client_target(target, side_only_client_project_classes):
                    findings.append(
                        GtsrFinding(
                            "bytecode.client_catch_type",
                            class_path,
                            f"Method {method.name}{method.descriptor} exception table references client-only class {target}",
                        )
                    )
            top_level = internal_name.split("$", 1)[0]
            body_targets: set[str] = set(method.insn_classes)
            for bsm_idx in method.bootstrap_indices:
                if 0 <= bsm_idx < len(cls.bootstrap_classes):
                    body_targets.update(cls.bootstrap_classes[bsm_idx])
            if top_level in common_mixins:
                for target in sorted(body_targets):
                    if _is_forbidden_client_target(target, side_only_client_project_classes) or target.startswith(
                        CLIENT_PACKAGE_PREFIX
                    ) or target == CLIENT_PROXY_PREFIX or target.startswith(CLIENT_PROXY_PREFIX + "$"):
                        findings.append(
                            GtsrFinding(
                                "bytecode.common_mixin_client_ref",
                                class_path,
                                f"Common mixin method {method.name}{method.descriptor} bytecode references client class {target}",
                            )
                        )
            elif method.name.startswith("lambda$"):
                for target in sorted(body_targets):
                    if _is_forbidden_client_target(target, side_only_client_project_classes):
                        findings.append(
                            GtsrFinding(
                                "bytecode.client_lambda",
                                class_path,
                                f"Unannotated synthetic lambda {method.name}{method.descriptor} references client-only class {target}",
                            )
                        )

    return findings


def _find_codegt_tools(repo: Path) -> Path | None:
    for parent in repo.parents:
        if (parent / "tools" / "mod_lint.py").is_file():
            return parent / "tools"
    return None


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Verify GTSR boundaries and copy hygiene")
    parser.add_argument("--repo", default=str(Path(__file__).resolve().parents[1]))
    parser.add_argument("--jar", action="append", default=[], help="Optional built JAR(s) to scan for dedicated-server client class leaks")
    parser.add_argument("--with-mod-lint", action="store_true")
    args = parser.parse_args(argv)

    repo = Path(args.repo).resolve()
    findings = verify_gtsr_repo(repo)
    for jar_arg in args.jar:
        findings.extend(verify_jar_client_boundaries(Path(jar_arg)))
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
            # Limit the command line on Windows even with all three quest lines installed.
            for start in range(0, len(bqs), 64):
                paths = [str(path) for path in bqs[start:start + 64]]
                rc = subprocess.run([py, "-B", "-X", "utf8", str(copy_lint), "--carrier", "bq", *paths]).returncode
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
