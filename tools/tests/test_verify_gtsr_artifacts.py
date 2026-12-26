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
SUPPORT = gate.PROVIDER.replace(".", "/") + ".class"
NESTED = SUPPORT.replace(".class", "$1.class")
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
        self.lab = self.root / "gtsr-testlab.jar"
        manifest = ("Manifest-Version: 1.0\r\nMiaokatze-Source-Commit: " + COMMIT +
                    "\r\nMiaokatze-Source-Dirty: false\r\n")
        self.base = {
            gate.MANIFEST: manifest,
            "mcmod.info": '{"modList":[{"modid":"gtsr","version":"v1"}]}',
            MAIN: "main",
            gate.SPI.replace(".", "/") + ".class": "spi",
            PROBE.split("$")[0] + ".class": "biomes",
            PROBE: "production",
        }
        self.extra = {SUPPORT: "support", NESTED: "anonymous"}
        for source_set, names in (("main", self.base), ("testlab", self.extra)):
            for name in names:
                if name.endswith(".class"):
                    self.compile_fixture(source_set, name)
        self.base[gate.MOD + "Tags.class"] = "generated"
        self.extra[gate.SERVICE] = gate.PROVIDER + "\n"
        self.extra[gate.MANIFEST] = manifest + "Miaokatze-Testlab-Variant: replacement\r\n"

    def compile_fixture(self, source_set, name):
        compiled = self.root / "build/classes/java" / source_set / name
        compiled.parent.mkdir(parents=True, exist_ok=True)
        compiled.touch()
        if "$" not in name:
            source = (self.root / "src" / source_set / "java" / name).with_suffix(".java")
            source.parent.mkdir(parents=True, exist_ok=True)
            source.touch()

    def check_pair(self, *, remove=(), **kwargs):
        for path, entries in ((self.normal, self.base), (self.lab, self.base | self.extra)):
            with zipfile.ZipFile(path, "w") as jar:
                for name, data in entries.items():
                    if path != self.lab or name not in remove:
                        jar.writestr(name, data)
        return gate.verify(self.normal, self.lab, root=self.root, **kwargs)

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
            self.check_pair()
        pack({**leaves, quest: b"{}"})
        with self.assertRaisesRegex(ValueError, "Changed BQ leaf"):
            self.check_pair()
        pack(leaves)
        self.assertEqual("PASS", self.check_pair()["status"])
        self.extra[prefix + "Quests/"] = b""
        with self.assertRaisesRegex(ValueError, "Loose BQ"):
            self.check_pair()

    def add_class_files(self):
        for entries in (self.base, self.extra):
            for name in entries:
                if name.endswith(".class"):
                    entries[name] = empty_class(name)

    def test_byte_identical_pair_with_real_gameplay_probe(self):
        self.add_class_files()
        report = self.check_pair(release=True, expected_commit=COMMIT)
        self.assertEqual("PASS", report["status"])
        self.assertEqual(5, report["sharedClasses"])
        self.assertEqual(7, report["testlabClasses"])
        self.assertEqual(0, report["differentClasses"])
        self.assertEqual([], report["leaks"])
        self.assertEqual([], report["clientReferences"])

    def test_release_rejects_client_class_in_shared_or_testlab_only_code(self):
        for target in (MAIN, NESTED):
            with self.subTest(target=target):
                self.add_class_files()
                source = self.base if target == MAIN else self.extra
                source[target] = empty_class(target, "net/minecraft/client/gui/GuiScreen")
                report = self.check_pair(release=True, expected_commit=COMMIT)
                self.assertEqual("FAIL", report["status"])
                self.assertEqual(0, report["differentClasses"])
                affected = {e["jar"] for e in report["clientReferences"] if e["path"] == target}
                self.assertEqual({self.normal.name, self.lab.name} if target == MAIN else {self.lab.name}, affected)

    def test_missing_shared_missing_nested_and_changed_bytes(self):
        self.extra[MAIN] = "changed"
        report = self.check_pair(remove=[PROBE, NESTED])
        self.assertEqual("FAIL", report["status"])
        self.assertEqual(1, report["differentClasses"])
        self.assertCountEqual([PROBE, NESTED], report["missingTestlab"])
        self.assertEqual([MAIN], report["changed"])

    def test_leaks_even_when_identical_in_both(self):
        bad = {"org/junit/Test.class", "net/jqwik/api/Property.class", gate.SERVICE, SUPPORT,
               "test/data.json", "lib/nested.jar", gate.MOD + "common/testlab/TestLabBootstrap.class",
               PROBE.replace("EntryProbe", "DebugProbe"), gate.MOD + "main/OfflineSelfTest.class"}
        self.base.update(dict.fromkeys(bad, "copied"))
        self.base[MAIN] = "Lorg/junit/jupiter/api/Test;"
        self.assertCountEqual(bad | {MAIN}, self.check_pair()["leaks"])

    def test_compiling_probe_as_main_cannot_bypass_gate(self):
        name = gate.MOD + "main/DebugProbe.class"
        self.compile_fixture("main", name)
        self.base[name] = "probe"
        self.assertEqual([name], self.check_pair()["leaks"])

    def test_unexpected_implementation_and_missing_production_class(self):
        del self.base[PROBE]
        self.extra["stray.class"] = "extra"
        report = self.check_pair()
        self.assertEqual([PROBE], report["missingNormal"])
        self.assertEqual(["stray.class"], report["unexpectedTestlab"])

    def test_resource_drift_fails_even_when_every_class_matches(self):
        self.base["assets/gtsr/lang/en_US.lang"] = "a=b"
        self.extra["assets/gtsr/lang/en_US.lang"] = "a=c"
        report = self.check_pair()
        self.assertEqual("FAIL", report["status"])
        self.assertEqual(0, report["differentClasses"])
        self.assertEqual(["assets/gtsr/lang/en_US.lang"], report["changed"])

    def test_missing_from_both_source_set_output_and_archive(self):
        path = "src/testlab/java/com/miaokatze/gtsr/common/dimension/testlab/NewScenario.java"
        (self.root / path).touch()
        with self.assertRaisesRegex(ValueError, "NewScenario"):
            self.check_pair()

    def test_missing_or_extra_provider_rejected(self):
        with self.assertRaises(KeyError):
            self.check_pair(remove=[gate.SERVICE])
        self.extra[gate.SERVICE] += "another.Provider"
        with self.assertRaisesRegex(ValueError, "provider"):
            self.check_pair()

    def test_mismatched_variant_source_and_dirty_release(self):
        with self.assertRaisesRegex(ValueError, "commit"):
            self.check_pair(expected_commit="b" * 40)
        before = self.extra[gate.MANIFEST]
        for token in ("replacement", COMMIT, "false"):
            self.extra[gate.MANIFEST] = before.replace(token, "wrong")
            with self.assertRaisesRegex(ValueError, "manifest"):
                self.check_pair()
        self.extra[gate.MANIFEST] = before.replace("false", "true")
        self.base[gate.MANIFEST] = self.base[gate.MANIFEST].replace("false", "true")
        self.assertTrue(self.check_pair()["sourceDirty"])
        with self.assertRaisesRegex(ValueError, "dirty"):
            self.check_pair(release=True)

    def test_duplicate_fails_with_machine_readable_exit(self):
        self.check_pair()
        with self.assertWarns(UserWarning), zipfile.ZipFile(self.lab, "a") as jar:
            jar.writestr(MAIN, "main")
        with redirect_stdout(StringIO()) as out:
            rc = gate.main(["--normal", str(self.normal), "--testlab", str(self.lab)])
        self.assertEqual(1, rc)
        self.assertIn("Duplicate", json.loads(out.getvalue())["error"])
