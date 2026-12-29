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

    def test_linked_core_version_in_readme_table(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            for version in ("1.0.3", "1.0.4"):
                (root / "README.md").write_text(
                    f"| [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) **{version}+** |",
                    encoding="utf-8",
                )
                expected = set() if version == "1.0.3" else {"readme.core_version_drift"}
                self.assertEqual({f.rule for f in vgb.verify_gtsr_repo(root)}, expected)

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

    def test_client_references_outside_imports(self) -> None:
        for source in (
            "interface Api { net.minecraft.client.Minecraft client(); }",
            "class Api { int type = org.lwjgl.opengl.GL11.GL_TEXTURE_2D; }",
            "class Api { Class<?> cls = net /* prose */ . minecraft .client.gui.Gui.class; }",
            "import static org.lwjgl.opengl.GL11.*;",
            "import com.miaokatze.miaokatzecore.client.miaomodel.ModelCache;",
            'class Api { String url = "https://test"; org.lwjgl.input.Mouse mouse; }',
        ):
            with self.subTest(source=source), tempfile.TemporaryDirectory() as td:
                _make_repo(Path(td), api_import=source)
                self.assertIn("api.client_import", {f.rule for f in vgb.verify_gtsr_repo(Path(td))})

    def test_api_comments_literals_and_similar_packages_are_not_references(self) -> None:
        source = r'''
            // org.lwjgl.opengl.GL11
            /*
            import net.minecraft.client.Minecraft;
            */
            class Api {
                String example = "quote: \" org.lwjgl.input.Mouse //";
                char quote = '"';
                String block = """
                    import static org.lwjgl.opengl.GL11.*;
                    net.minecraft.client.Minecraft
                    """;
                net.minecraft.clientish.Widget other;
                vendor.org.lwjgl.Widget shaded;
            }
        '''
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td), api_import=source)
            self.assertEqual(vgb.verify_gtsr_repo(Path(td)), [])

    def test_optional_dependency_gradle_notations(self) -> None:
        for notation in (
            'api "com.github.GTNewHorizons:Botania:${version}:dev"',
            "implementation 'thaumcraft:Thaumcraft:1.7.10:dev'",
            'dependencies { runtimeOnly( /* wrapped */ rfg.deobf("com.github.GTNewHorizons:Angelica:1")) }',
            'dependencies.add("compileOnlyApi", "com.github.GTNewHorizons:waila:1")',
            "compile group: 'com.github.GTNewHorizons', name: 'BetterQuesting', version: '1'",
            "implementation(\n name: 'Postea', version: ver, group: 'com.github.GTNewHorizons'\n)",
            'shadowImplementation("com.github.GTNewHorizons:Botania")',
            'runtimeOnly("other:library:1", "com.github.GTNewHorizons:Angelica:1")',
            'def visible = configurations.implementation\nimplementation("com.github.GTNewHorizons:Botania:1")',
            'api("other:library:1", rfg.deobf("com.github.GTNewHorizons:Angelica:1"))',
            "api(group: 'com.github.GTNewHorizons', version: libs.version.get(), name: 'waila')",
        ):
            with self.subTest(notation=notation), tempfile.TemporaryDirectory() as td:
                _make_repo(Path(td), extra_dep=notation)
                self.assertIn("deps.optional_pom_leak", {f.rule for f in vgb.verify_gtsr_repo(Path(td))})

    def test_optional_dependency_non_publishing_examples(self) -> None:
        deps = """
            // runtimeOnly 'com.github.GTNewHorizons:Angelica:1'
            /*
            api("thaumcraft:Thaumcraft:1")
            */
            def example = 'api "com.github.GTNewHorizons:Botania:1"'
            def message = /api("com.github.GTNewHorizons:Botania:1")/
            def multiline = $/runtimeOnly "thaumcraft:Thaumcraft:1"/$
            def visible = configurations.implementation
            compileOnly("com.github.GTNewHorizons:Botania:1")
            testCompileOnly 'com.github.GTNewHorizons:waila:1'
            testImplementation("com.github.GTNewHorizons:BetterQuesting:1")
            api("com.github.GTNewHorizons:BotaniaAddon:1")
            implementation(group: 'other', name: 'Postea', version: '1')
        """
        with tempfile.TemporaryDirectory() as td:
            _make_repo(Path(td), extra_dep=deps)
            self.assertEqual(vgb.verify_gtsr_repo(Path(td)), [])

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

    def test_agents_md_size_limit(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            (root / "AGENTS.md").write_bytes(b"a" * 1500)
            self.assertEqual(vgb.verify_gtsr_repo(root), [])
            (root / "AGENTS.md").write_bytes(b"a" * 1501)
            self.assertIn("agents.oversize", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def _write_mte_id(self, root: Path, enum_body: str, guards: str | None = None) -> None:
        default_guards = (
            "public static final int RETIRED_MINERAL_CENTER_RELATIVE = 272;\n"
            "public static final int RETIRED_CLUSTER_MIN_RELATIVE = 351;\n"
            "public static final int RETIRED_CLUSTER_MAX_RELATIVE = 364;\n"
            "public static final int MAX_ALLOWED_RELATIVE_EXCLUSIVE = 365;\n"
            "MetaTileEntityID(int relative) {\n"
            "  if (isRetiredController(relative)) throw new IllegalArgumentException();\n"
            "  if (relative == RETIRED_MINERAL_CENTER_RELATIVE) throw new IllegalArgumentException();\n"
            "  if (relative >= RETIRED_CLUSTER_MIN_RELATIVE && relative <= RETIRED_CLUSTER_MAX_RELATIVE) throw new IllegalArgumentException();\n"
            "  if (relative >= MAX_ALLOWED_RELATIVE_EXCLUSIVE) throw new IllegalArgumentException();\n"
            "}\n"
        )
        mte = root / vgb.MTE_ID_REL
        mte.parent.mkdir(parents=True, exist_ok=True)
        mte.write_text(
            f"package com.miaokatze.gtsr.common.api.enums;\npublic enum MetaTileEntityID {{\n{enum_body}\n;\n{guards if guards is not None else default_guards}\n}}\n",
            encoding="utf-8",
        )

    def test_meta_tile_entity_id_valid_passes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            self._write_mte_id(
                root,
                "REINFORCED_BRICK_BLAST_FURNACE(156),\nORE_INTEGRATION_CENTER(158),\n"
                "STEAM_HUB_ARRAY_NEW(53),\nREDSTONE_HATCH(267),\nHIGH_PRESSURE_STEAM_HATCH(277)",
            )
            self.assertEqual(vgb.verify_gtsr_repo(root), [])

    def test_meta_tile_entity_id_272_reservation_enforced(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            self._write_mte_id(root, "LEGACY_CENTER(272)")
            self.assertIn("mte_id.occupied_272", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_meta_tile_entity_id_351_to_364_tombstone_enforced(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            self._write_mte_id(root, "RETIRED_CLUSTER_NODE(351)")
            self.assertIn("mte_id.occupied_tombstone", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_meta_tile_entity_id_365_plus_blocked(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            self._write_mte_id(root, "OVER_BOUNDARY(365)")
            self.assertIn("mte_id.occupied_gt5u_boundary", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_retired_controller_numbers_cannot_be_reassigned(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            for rel in (*range(50, 53), *range(100, 110), *range(150, 156), 157, *range(200, 204)):
                with self.subTest(relative_id=rel):
                    self._write_mte_id(root, f"UNRELATED({rel})")
                    self.assertIn("mte_id.retired_controller", {f.rule for f in vgb.verify_gtsr_repo(root)})

    def test_retired_controller_guard_required_even_when_slots_are_empty(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _make_repo(root)
            self._write_mte_id(root, "STEAM_HUB_ARRAY_NEW(53)")
            mte = root / vgb.MTE_ID_REL
            source = mte.read_text(encoding="utf-8")
            mte.write_text(source.replace("if (isRetiredController", "// if (isRetiredController"), encoding="utf-8")
            self.assertEqual(
                {f.rule for f in vgb.verify_gtsr_repo(root)}, {"mte_id.missing_controller_reservation"}
            )


if __name__ == "__main__":
    unittest.main()
