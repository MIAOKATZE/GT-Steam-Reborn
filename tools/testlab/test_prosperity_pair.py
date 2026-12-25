"""Offline only. Neither SSH nor a game JVM is required."""
from pathlib import Path
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch
import uuid

sys.path.insert(0, str(Path(__file__).resolve().parent))
import prosperity_pair as pair


class PairTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.args = SimpleNamespace(run=str(uuid.uuid4()), lane="guns", timeout=10)

    def test_replace_only_material_ids(self):
        prefix = b"other {\r\n material-id {\r\n I:Tin=12\r\n }\r\n}\r\nmaterials {\r\n material-id {\r\n"
        suffix = b" }\r\n durability {\r\n I:Tin=42\r\n }\r\n}\r\n"
        path = self.root / "TGregworks.cfg"
        path.write_bytes(prefix + b" I:Tin=1\r\n I:Old=2\r\n" + suffix)
        pair.align_materials(path, {"Tin": 9, "Zircaloy-4": 6}, self.root)
        self.assertEqual(path.read_bytes(), prefix + b"        I:Tin=9\r\n        I:Zircaloy-4=6\r\n" + suffix)
        report = pair.host.read(self.root / "material-ids.json")
        self.assertEqual(report["changes"]["Old"], {"before": 2, "after": None})
        self.assertEqual(report["merged"], {"Tin": 9, "Zircaloy-4": 6})

    def test_ambiguous_and_non_integer_settings_rejected(self):
        section = "material-id {\nI:Tin=1\n}\n"
        for data in [section, "materials {\n" + section * 2 + "}\n",
                     "materials {\nmaterial-id {\nI:Tin=2\nI:Tin=3\n}\n}\n",
                     "materials {\nmaterial-id {\nB:Tin=true\n}\n}\n"]:
            with self.subTest(data=data), self.assertRaises(ValueError):
                pair.material_ids(data)

    def test_registered_baseline_unchanged_on_failure(self):
        source = self.root / "registered"
        (source / "mods").mkdir(parents=True)
        (source / "config").mkdir()
        (source / pair.TGREG).write_bytes(b"baseline")
        (source / "options.txt").write_bytes(b"original")
        private = self.root / self.args.run
        cleanup = {}
        with self.assertRaisesRegex(RuntimeError, "mock disconnect"):
            with pair.profiles({"_path": source}, private, self.root / "out", self.args.run,
                               [], {}, cleanup) as (copies, _, lock):
                self.assertTrue(lock.is_file())
                self.assertEqual(set(copies), set(pair.ACTORS))
                for profile in copies.values():
                    self.assertTrue(pair.host.configuration(profile, "gtsr")["enabled"])
                    (profile / pair.TGREG).write_bytes(b"changed")
                raise RuntimeError("mock disconnect")
        self.assertFalse(lock.exists())
        self.assertFalse(private.exists())
        self.assertTrue(cleanup["leaseReleased"])
        self.assertTrue(cleanup["baselineUnchanged"])
        self.assertEqual((source / pair.TGREG).read_bytes(), b"baseline")
        self.assertEqual((source / "options.txt").read_bytes(), b"original")

    def test_private_server_settings(self):
        original = b"server-port=25999\nserver-ip=0.0.0.0\ngamemode=1\nonline-mode=true\n"
        (self.root / "server.properties").write_bytes(original)
        private = self.root / "dedicated"
        private.mkdir()
        port = pair.server_settings(self.root, private, private / "MiaoHost-owned")
        self.assertEqual(port, 25999)
        props = pair.host.properties(private / "server.properties")
        for k, v in {"gamemode": "0", "online-mode": "false", "white-list": "true", "server-ip": "127.0.0.1",
                     "level-name": "MiaoHost-owned", "level-seed": pair.RANGE_SEED, "enable-rcon": "false"}.items():
            self.assertEqual(props[k], v)
        self.assertEqual(pair.host.read(private / "ops.json"), [])
        self.assertEqual({p["name"]: p["uuid"] for p in pair.host.read(private / "whitelist.json")}, pair.ACTORS)
        self.assertEqual((self.root / "server.properties").read_bytes(), original)

    def test_offline_actor_command(self):
        spec = {"command": ["java", "-Xmx8G", "-Dgtsr.uiqa.enabled=true", "--username", "old", "--uuid", "0",
                            "--width", "0", "--height", "0", "--gameDir", "registered"]}
        for actor, uid in pair.ACTORS.items():
            command = pair.client_command(self.args, spec, actor, self.root / actor, self.root, 3456)
            for flag, val in {"--username": actor, "--uuid": uid, "--gameDir": str(self.root / actor),
                              "--width": "1280", "--height": "720"}.items():
                self.assertEqual(command[command.index(flag) + 1], val)
            self.assertIn("-Dgtsr.testlab.raid.lane=guns", command)
            self.assertIn("-Dgtsr.testlab.raid.port=3456", command)
            self.assertNotIn("-Dgtsr.uiqa.enabled=true", command)
            self.assertEqual([arg for arg in command if arg.startswith("-Xmx")], ["-Xmx4G"])

    def test_record_only_on_the_private_clients_in_raid_lanes(self):
        spec = {"command": ["java", "-Dgtsr.testlab.raid.record=true", "--username", "old", "--uuid", "0",
                            "--width", "0", "--height", "0", "--gameDir", "registered"]}
        for actor in pair.ACTORS:
            for enabled in (False, True):
                for lane in ("boss", "all", "guns"):
                    self.args.lane, self.args.record = lane, enabled
                    command = pair.client_command(self.args, spec, actor, self.root / actor, self.root, 3456)
                    expected = enabled and lane != "guns"
                    self.assertEqual(command.count("-Dgtsr.testlab.raid.record=true"), int(expected))

    def test_memory_wait_observes_host_failure(self):
        box = Mock(run_id=self.args.run)
        box.read.return_value = {"runId": self.args.run, "ok": False, "error": "offline host failure"}
        with patch.object(pair.host, "available_memory", return_value=0), patch.object(pair.time, "sleep") as pause:
            with self.assertRaisesRegex(RuntimeError, "offline host failure"):
                pair.client_memory(box, self.root / "lease.json")
            pause.assert_not_called()

    def test_failed_report_stops_both_clients(self):
        children = {}
        copies = {name: self.root / name for name in pair.ACTORS}

        def launch(stack, args, spec, actor, profile, output, port, processes, cleanup):
            processes[actor] = Mock()
            processes[actor].poll.return_value = None
            pair.host.write(output / "report.json", {"runId": args.run, "ok": False, "error": "mock failure"})

        with patch.object(pair, "align_materials"), patch.object(pair, "start_client", launch), \
                patch.object(pair, "client_memory"), self.assertRaisesRegex(RuntimeError, "mock failure"):
            pair.clients(self.args, self.root, None, 3456, {}, {}, copies, children,
                         self.root / "lease.json", {"cleanup": {}})
        for profile in copies.values():
            self.assertEqual(pair.host.read(profile / "stop.json"), {"runId": self.args.run})

    def test_foreign_or_non_boolean_results_cannot_pass(self):
        for value in [{"runId": "foreign", "ok": True}, {"runId": self.args.run, "ok": 1}]:
            with self.assertRaises((ValueError, RuntimeError)):
                pair.check_report(value, self.args.run, "test")

    def receipts(self, lane):
        reports = {}
        for tick, actor in enumerate(("server", *pair.ACTORS), 1):
            data = {"runId": self.args.run, "actor": actor, "ok": True, "step": 255,
                    "step-1": dict(trackedPeer=True, rangeFloor=True), "step-255": {}, "tgregworks.ids": {str(i): i for i in range(18)}}
            if actor == "server":
                data["step-1"]["worldSeed"] = pair.RANGE_SEED
            reports[actor] = data
            if lane != "boss":
                for n in range(100, 117):
                    data[f"step-{n}"] = dict(stage=str(n), serial=n, shots=n % 2, magazine=1, reserve=2,
                                              mode=0, target=n + 20, hpAfter=900, shotAge=tick)
                for n, mode, shots, mag, stock, refund in (
                        (104, 0, 0, 12, 48, None), (105, 0, 1, 11, 48, None),
                        (106, 1, 0, 12, 47, 59), (107, 2, 0, 8, 51, 59),
                        (108, 2, 2, 6, 51, None), (109, 0, 0, 12, 45, 57)):
                    data[f"step-{n}"].update(shots=shots, magazine=mag, reserve=stock, mode=mode, refunded=refund)
                data["step-108"]["drumTicks"] = 4
            if lane != "guns":
                for n in (*range(10, 43), *range(50, 65)):
                    data[f"step-{n}"] = dict(world=42, pilot=[42], watch=[42], stage=str(n), site="site",
                                              entity=11, kind="boss", uuid="body", state=2, phase=1, skill=tick,
                                              hp=100000, max=100000, layers=100, binding="battle")
                data["step-32"].update(nativeRays=True, glassIntact=True, scar=True, before=999000, after=899100)
                for n in (13, 23):
                    data[f"step-{n}"].update(spawn=[-3, 50, 5], atRespawn=[42, -2.5, 50, 5.5, 20])
                    data[f"step-{n + 1}"]["escapeDimension"] = 0
                for n, maximum, samples in (
                        (51, 100000, [(1, 481.76443, 1), (34, 16346.99, 17), (39, 18750.812, 19)]),
                        (56, 160000, [(1, 770.22595, 1), (36, 27693.135, 28), (36, 27693.135, 28)]),
                        (61, 240000, [(1, 1200.995, 2), (32, 38400.84, 39), (25, 30000.875, 31)])):
                    age, hp, layers = samples[tick - 1]
                    data[f"step-{n}"].update(state=1, revivalTicks=age, hp=hp, max=maximum, layers=layers)
                for n in (54, 59, 64):
                    data[f"step-{n}"].update(departedEntity=11, entity=-1, scene=False, layers=0)
        return reports

    def test_lanes_allow_different_sample_ticks(self):
        for lane in ("guns", "boss", "all"):
            with self.subTest(lane=lane):
                reports = self.receipts(lane)
                self.assertEqual(pair.check_pair(reports, self.args.run, lane), reports["server"]["tgregworks.ids"])
                with patch.dict(reports["server"], step=111), self.assertRaisesRegex(ValueError, "unfinished"):
                    pair.check_pair(reports, self.args.run, lane)
                with patch.dict(reports["GtsrPilot"], {"step-999": {}}), self.assertRaisesRegex(ValueError, "step-999"):
                    pair.check_pair(reports, self.args.run, lane)
                del reports["GtsrWatch"]["step-1"]
                with self.assertRaisesRegex(ValueError, "step-1"):
                    pair.check_pair(reports, self.args.run, lane)

    def test_matching_clients_cannot_hide_drum_loss_or_duplication(self):
        for step, key in ((106, "refunded"), (107, "magazine"), (108, "reserve"), (108, "drumTicks"), (109, "refunded")):
            for delta in (-1, 1):
                reports = self.receipts("guns")
                for doc in reports.values():
                    doc[f"step-{step}"][key] += delta
                with self.subTest(step=step, key=key, delta=delta), self.assertRaisesRegex(ValueError, "QLZ04"):
                    pair.check_pair(reports, self.args.run, "guns")

    def test_individually_successful_receipts_can_disagree(self):
        reports = self.receipts("all")
        for actor, step, key, wrong in (
                ("server", 1, "worldSeed", "0"),
                ("GtsrWatch", 1, "trackedPeer", False), ("GtsrPilot", 1, "rangeFloor", False),
                ("GtsrPilot", 101, "serial", 0), ("GtsrWatch", 103, "shots", True), ("GtsrWatch", 107, "reserve", 0),
                ("GtsrWatch", 107, "refunded", 0), ("GtsrPilot", 108, "hpAfter", 0),
                ("GtsrWatch", 115, "hpAfter", 0), ("GtsrPilot", 15, "hp", 1),
                ("GtsrWatch", 21, "entity", 0), ("GtsrWatch", 23, "world", 0),
                ("server", 13, "atRespawn", [0, -2.5, 50, 5.5, 20]), ("server", 24, "escapeDimension", 42),
                ("server", 32, "nativeRays", False), ("server", 32, "glassIntact", False),
                ("server", 32, "scar", False), ("server", 32, "after", 999000),
                ("server", 36, "binding", "new"), ("GtsrPilot", 51, "hp", 100),
                ("GtsrWatch", 53, "layers", 1), ("GtsrPilot", 64, "departedEntity", 0)):
            with self.subTest(actor=actor, step=step, key=key), \
                    patch.dict(reports[actor][f"step-{step}"], {key: wrong}), self.assertRaises(ValueError):
                pair.check_pair(reports, self.args.run, "all")

        reports["GtsrWatch"] = reports["GtsrPilot"]
        with self.assertRaisesRegex(ValueError, "actor"):
            pair.check_pair(reports, self.args.run, "all")


if __name__ == "__main__":
    unittest.main()
