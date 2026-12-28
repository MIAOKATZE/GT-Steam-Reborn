from contextlib import redirect_stdout
from io import BytesIO, StringIO
import json
from pathlib import Path
import struct
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import verify_gtsr_artifacts as gate


MAIN = gate.MOD + "main/GTSteamReborn.class"
PROBE = gate.MOD + "common/dimension/framework/GTSRBiomeAuthority$EntryProbe.class"
COMMIT = "a" * 40


def empty_class(path, parent="java/lang/Object"):
    """A Java 8 class with only its name and superclass in the constant pool."""
    def name(text, index):
        data = text.encode("ascii")
        return struct.pack(">BH", 1, len(data)) + data + struct.pack(">BH", 7, index)

    return (struct.pack(">IHHH", 0xCAFEBABE, 0, 52, 5) + name(path[:-6], 1) + name(parent, 3)
            + struct.pack(">7H", 0x21, 2, 4, 0, 0, 0, 0))


class ArtifactGateTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.normal = self.root / "gtsr.jar"
        manifest = ("Manifest-Version: 1.0\r\nMiaokatze-Source-Commit: " + COMMIT +
                    "\r\nMiaokatze-Source-Dirty: false\r\n")
        self.base = {
            gate.MANIFEST: manifest,
            "mcmod.info": '{"modList":[{"modid":"gtsr","version":"v1"}]}',
            MAIN: "main",
            PROBE.split("$")[0] + ".class": "biomes",
            PROBE: "production",
        }
        for name in self.base:
            if name.endswith(".class"):
                self.compile_fixture("main", name)
        self.base[gate.MOD + "Tags.class"] = "generated"

    def compile_fixture(self, source_set, name):
        compiled = self.root / "build/classes/java" / source_set / name
        compiled.parent.mkdir(parents=True, exist_ok=True)
        compiled.touch()
        if "$" not in name:
            source = (self.root / "src" / source_set / "java" / name).with_suffix(".java")
            source.parent.mkdir(parents=True, exist_ok=True)
            source.touch()

    def check_archive(self, **kwargs):
        with zipfile.ZipFile(self.normal, "w") as jar:
            for name, data in self.base.items():
                jar.writestr(name, data)
        return gate.verify(self.normal, root=self.root, **kwargs)

    def test_bq_pack_requires_identical_native_paths_and_raw_bytes(self):
        prefix = "assets/gtsr/bqquests/"
        source = self.root / "src/main/resources"
        line = prefix + "QuestLines/a/QuestLine.json"
        entry = prefix + "QuestLines/a/quest.json"
        quest = prefix + "Quests/a/quest.json"
        manifest = {"questLines": [{"lineFile": line, "entries": [{"questFile": quest, "entryFile": entry}]}]}
        leaves = {line: b"{}", entry: b"{ }", quest: b"{  }"}
        self.base[prefix + "index.json"] = json.dumps(manifest).encode()
        for path, data in {**leaves, prefix + "index.json": self.base[prefix + "index.json"]}.items():
            (source / path).parent.mkdir(parents=True, exist_ok=True)
            (source / path).write_bytes(data)
        def pack(files):
            buffer = BytesIO()
            with zipfile.ZipFile(buffer, "w") as inner:
                for path, data in files.items():
                    inner.writestr(path, data)
            self.base[prefix + "leaves.zip"] = buffer.getvalue()
        pack({line: leaves[line], entry: leaves[entry]})
        with self.assertRaisesRegex(ValueError, "inventory"):
            self.check_archive()
        pack({**leaves, quest: b"{}"})
        with self.assertRaisesRegex(ValueError, "Changed BQ leaf"):
            self.check_archive()
        pack(leaves)
        self.assertEqual("PASS", self.check_archive()["status"])
        self.base[prefix + "Quests/"] = b""
        with self.assertRaisesRegex(ValueError, "Loose BQ"):
            self.check_archive()

    def add_class_files(self):
        for name in self.base:
            if name.endswith(".class"):
                self.base[name] = empty_class(name)

    def test_production_gameplay_probe_is_allowed(self):
        self.add_class_files()
        report = self.check_archive(release=True, expected_commit=COMMIT)
        self.assertEqual("PASS", report["status"])
        self.assertEqual(4, report["normalClasses"])
        self.assertEqual([], report["leaks"])
        self.assertEqual([], report["clientReferences"])

    def test_release_rejects_client_class_from_shared_code(self):
        self.add_class_files()
        self.base[MAIN] = empty_class(MAIN, "net/minecraft/client/gui/GuiScreen")
        report = self.check_archive(release=True, expected_commit=COMMIT)
        self.assertEqual("FAIL", report["status"])
        self.assertIn(MAIN, {e["path"] for e in report["clientReferences"]})

    def test_leaks_even_without_a_dedicated_test_source_set(self):
        bad = {"org/junit/Test.class", "net/jqwik/api/Property.class",
               "META-INF/services/com.miaokatze.gtsr.main.LabLifecycle",
               "test/data.json", "lib/nested.jar", gate.MOD + "common/testlab/TestLabBootstrap.class",
               PROBE.replace("EntryProbe", "DebugProbe"), gate.MOD + "main/OfflineSelfTest.class"}
        self.base.update(dict.fromkeys(bad, "copied"))
        for ref in ("Lorg/junit/jupiter/api/Test;", "testLabEnabled", "gtsrtest", "com.example.LabLifecycle"):
            with self.subTest(reference=ref):
                self.base[MAIN] = ref
                self.assertCountEqual(bad | {MAIN}, self.check_archive()["leaks"])

    def test_service_provider_cannot_hide_an_optional_implementation(self):
        service = "META-INF/services/com.example.Load"
        self.base[service] = "com.miaokatze.gtsr.common.dimension.testlab.TestLabSupport"
        self.assertEqual([service], self.check_archive()["leaks"])

    def test_compiling_probe_as_main_cannot_bypass_gate(self):
        name = gate.MOD + "main/DebugProbe.class"
        self.compile_fixture("main", name)
        self.base[name] = "probe"
        self.assertEqual([name], self.check_archive()["leaks"])

    def test_unexpected_implementation_and_missing_production_class(self):
        del self.base[PROBE]
        self.base["stray.class"] = "extra"
        report = self.check_archive()
        self.assertEqual([PROBE], report["missingNormal"])
        self.assertEqual(["stray.class"], report["unexpectedNormal"])

    def test_missing_from_both_source_set_output_and_archive(self):
        path = "src/main/java/com/miaokatze/gtsr/main/NewClass.java"
        (self.root / path).touch()
        with self.assertRaisesRegex(ValueError, "NewClass"):
            self.check_archive()

    def test_mismatched_variant_source_and_dirty_release(self):
        with self.assertRaisesRegex(ValueError, "commit"):
            self.check_archive(expected_commit="b" * 40)
        before = self.base[gate.MANIFEST]
        self.base[gate.MANIFEST] = before + "Miaokatze-Testlab-Variant: replacement\r\n"
        with self.assertRaisesRegex(ValueError, "variant"):
            self.check_archive()
        self.base[gate.MANIFEST] = before.replace("false", "true")
        self.assertTrue(self.check_archive()["sourceDirty"])
        with self.assertRaisesRegex(ValueError, "dirty"):
            self.check_archive(release=True)

    def test_duplicate_fails_with_machine_readable_exit(self):
        self.check_archive()
        with self.assertWarns(UserWarning), zipfile.ZipFile(self.normal, "a") as jar:
            jar.writestr(MAIN, "main")
        with redirect_stdout(StringIO()) as out:
            rc = gate.main(["--normal", str(self.normal)])
        self.assertEqual(1, rc)
        self.assertIn("Duplicate", json.loads(out.getvalue())["error"])
