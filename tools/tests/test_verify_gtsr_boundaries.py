#!/usr/bin/env python3
"""Unit tests for tools/verify_gtsr_boundaries.py."""
from __future__ import annotations

from contextlib import redirect_stderr, redirect_stdout
import io
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock

TOOLS_DIR = Path(__file__).resolve().parents[1]
if str(TOOLS_DIR) not in sys.path:
    sys.path.insert(0, str(TOOLS_DIR))

import verify_gtsr_boundaries as vgb  # noqa: E402


def _make_repo(root: Path, *, core_deps: str = "1.0.3", core_mod: str = "1.0.3", extra_dep: str = "", api_import: str = "") -> None:
    (root / "gradle.properties").write_text("RELEASE_VERSION = 2.2.18\nmodId = gtsr\n", encoding="utf-8")
    (root / "dependencies.gradle").write_text(
        f'def coreVersion = providers.gradleProperty("miaokatzeCoreVersion").getOrElse("{core_deps}")\n{extra_dep}\n',
        encoding="utf-8",
    )
    m = root / "src/main/java/com/miaokatze/gtsr/main/GTSteamReborn.java"
    m.parent.mkdir(parents=True, exist_ok=True)
    m.write_text(f'@Mod(modid = "gtsr", dependencies = "required-after:miaokatzecore@[{core_mod},)")\npublic class GTSteamReborn {{}}\n', encoding="utf-8")
    a = root / "src/main/java/com/miaokatze/gtsr/api/SampleApi.java"
    a.parent.mkdir(parents=True, exist_ok=True)
    a.write_text(f"package com.miaokatze.gtsr.api;\n{api_import}\npublic interface SampleApi {{}}\n", encoding="utf-8")
    for rel in vgb.REQUIRED_LEGAL_FILES:
        p = root / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text("ok\n", encoding="utf-8")


def _run_main(argv: list[str]) -> tuple[int, str, str]:
    out = io.StringIO()
    err = io.StringIO()
    with redirect_stdout(out), redirect_stderr(err):
        rc = vgb.main(argv)
    return rc, out.getvalue(), err.getvalue()


class VerifyGtsrBoundariesTests(unittest.TestCase):
    def test_valid_passes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td))
            self.assertEqual(vgb.verify_gtsr_repo(Path(td)), [])

    def test_core_drift_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td), core_deps="1.0.4", core_mod="1.0.3")
            self.assertIn("mod_annotation.core_version_drift", {f.rule for f in vgb.verify_gtsr_repo(Path(td))})

    def test_optional_pom_leak_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td), extra_dep='compileOnlyApi("thaumcraft:Thaumcraft:1.7.10-4.2.3.5:dev")')
            self.assertIn("deps.optional_pom_leak", {f.rule for f in vgb.verify_gtsr_repo(Path(td))})

    def test_api_client_import_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td), api_import="import net.minecraft.client.Minecraft;")
            self.assertIn("api.client_import", {f.rule for f in vgb.verify_gtsr_repo(Path(td))})

    def test_missing_core_default_in_dependencies_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            (root / "dependencies.gradle").write_text("dependencies {}\n", encoding="utf-8")
            self.assertIn("deps.missing_core_default", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_missing_mod_java_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            (root / "src/main/java/com/miaokatze/gtsr/main/GTSteamReborn.java").unlink()
            self.assertIn("mod_annotation.missing_mod_file", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_missing_core_dep_in_mod_annotation_detected(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            (root / "src/main/java/com/miaokatze/gtsr/main/GTSteamReborn.java").write_text(
                '@Mod(modid = "gtsr", dependencies = "required-before:gregtech;")\npublic class GTSteamReborn {}\n',
                encoding="utf-8",
            )
            self.assertIn("mod_annotation.missing_core_dep", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_with_mod_lint_fails_when_shared_tools_missing(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td) / "standalone"
            repo.mkdir()
            _make_repo(repo)
            rc, out, err = _run_main(["--repo", str(repo)])
            self.assertEqual(rc, 0)
            self.assertIn("GTSR_BOUNDARIES_OK", out)
            self.assertEqual(err, "")
            with mock.patch.object(vgb, "_find_codegt_tools", return_value=None):
                rc, out, err = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)
            self.assertIn("[ERROR]", err)
            self.assertIn("mod_lint.py", err)

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_bq(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            bq = repo / "src/main/resources/assets/gtsr/bqquests/Quests/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)
            self.assertIn("[ERROR]", err)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_propagates_mod_lint_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(3)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            rc, out, _ = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 3)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)

    def test_with_mod_lint_propagates_player_copy_lint_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text("import sys; sys.exit(4)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            bq = repo / "src/main/resources/assets/gtsr/bqquests/Quests/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            rc, out, _ = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 4)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)

    def test_with_mod_lint_passes_all_green(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            log = root / "copy_lint_calls.txt"
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text(
                "import pathlib, sys\n"
                f"with pathlib.Path({str(log)!r}).open('a', encoding='utf-8') as f:\n"
                "    f.write(' '.join(sys.argv[1:]) + '\\n')\n"
                "sys.exit(0)\n",
                encoding="utf-8",
            )
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            bq = repo / "src/main/resources/assets/gtsr/bqquests/Quests/LineA/q1.json"
            bq.parent.mkdir(parents=True, exist_ok=True)
            bq.write_text("{}\n", encoding="utf-8")
            ql = repo / "src/main/resources/assets/gtsr/bqquests/QuestLines/LineA/QuestLine.json"
            ql.parent.mkdir(parents=True, exist_ok=True)
            ql.write_text("{}\n", encoding="utf-8")
            tt = repo / "src/main/resources/assets/gtsr/tooltip/en_US.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 0)
            self.assertIn("GTSR_BOUNDARIES_OK", out)
            self.assertEqual(err, "")
            calls = log.read_text(encoding="utf-8").splitlines()
            self.assertEqual(len(calls), 2)
            self.assertIn("--carrier bq", calls[0])
            self.assertIn("q1.json", calls[0])
            self.assertIn("QuestLine.json", calls[0])
            self.assertIn("--carrier ui", calls[1])
            self.assertIn("en_US.json", calls[1])

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_questline_only(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            ql = repo / "src/main/resources/assets/gtsr/bqquests/QuestLines/LineA/QuestLine.json"
            ql.parent.mkdir(parents=True, exist_ok=True)
            ql.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_fails_when_player_copy_lint_missing_for_tooltip_only(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            tt = repo / "src/main/resources/assets/gtsr/tooltip/zh_CN.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, err = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 2)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)
            self.assertIn("player_copy_lint.py", err)

    def test_with_mod_lint_propagates_tooltip_copy_lint_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            tools = root / "tools"
            tools.mkdir()
            (tools / "mod_lint.py").write_text("import sys; sys.exit(0)\n", encoding="utf-8")
            (tools / "player_copy_lint.py").write_text("import sys; sys.exit(5)\n", encoding="utf-8")
            repo = root / "gtsr"
            repo.mkdir()
            _make_repo(repo)
            tt = repo / "src/main/resources/assets/gtsr/tooltip/en_US.json"
            tt.parent.mkdir(parents=True, exist_ok=True)
            tt.write_text("{}\n", encoding="utf-8")
            rc, out, _ = _run_main(["--repo", str(repo), "--with-mod-lint"])
            self.assertEqual(rc, 5)
            self.assertNotIn("GTSR_BOUNDARIES_OK", out)


if __name__ == "__main__":
    unittest.main()
