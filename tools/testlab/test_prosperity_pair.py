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
                               [], {}, cleanup, music=False) as (copies, _, lock):
                self.assertTrue(lock.is_file())
                self.assertEqual(set(copies), set(pair.ACTORS))
                for profile in copies.values():
                    self.assertTrue(pair.host.configuration(profile, "gtsr")["enabled"])
                    self.assertIn(b"soundCategory_music:0.0", (profile / "options.txt").read_bytes())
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
                for lane in ("boss", "all", "guns", "tree", "tree-focus"):
                    self.args.lane, self.args.record = lane, enabled
                    command = pair.client_command(self.args, spec, actor, self.root / actor, self.root, 3456)
                    self.assertIn("-Dgtsr.testlab.raid.lane=" + lane, command)
                    self.assertEqual(command.count("-Dgtsr.testlab.raid.record=true"), int(enabled))

    @unittest.skipUnless(pair.WAVE_HELPER.is_file(), "optional GTMD OpenAL capture helper unavailable")
    def test_private_wave_paths_preserve_unicode_and_isolate_each_actor(self):
        for actor in pair.ACTORS:
            folder = self.root / "独立录音 02" / actor
            folder.mkdir(parents=True)
            env = pair.openal().wave_output(folder)
            self.assertEqual(env["ALSOFT_DRIVERS"], "wave")
            cfg = Path(env["ALSOFT_CONF"])
            self.assertEqual(cfg.parent, folder)
            settings = cfg.read_text(encoding="utf-8").splitlines()
            for line in ("drivers=wave", "channels=stereo", "sample-type=int16", "frequency=48000",
                         "file=" + (folder / "game.wav").as_posix()):
                self.assertIn(line, settings)

    @unittest.skipUnless(pair.WAVE_HELPER.is_file(), "optional GTMD OpenAL capture helper unavailable")
    def test_guns_need_both_views_and_audible_pcm_at_firing_steps(self):
        import wave
        from PIL import Image

        def audio(path, sample, rate=48000):
            with wave.open(str(path), "wb") as stream:
                stream.setparams((2, 2, rate, 0, "NONE", "not compressed"))
                stream.writeframes(sample.to_bytes(2, "little") * (rate * 2))

        self.args.record = True
        steps = (101, 103, 105, 108, 111, 113, 115)
        header = "clip\tstep\tms\ttick\tfile\tgain\twallMs\n"
        rows = [f"{n}\t{n}\t0\t{n}\t{n}-0.jpg\t0\t{n*10}\n" for n in steps]
        cursors = "file\twallMs\twaveBytes\n" + "".join(f"{n}-0.jpg\t{n*10}\t{44+(n-100)*9600}\n" for n in steps)
        for actor, report in self.receipts("guns").items():
            pair.host.write(self.root / actor / "report.json", dict(report, recording="DRAINED"))
            if actor == "server":
                continue
            film = self.root / actor / "film"
            film.mkdir()
            for n in steps:
                Image.new("RGB", (960, 540)).save(film / f"{n}-0.jpg")
            (film / "frames.tsv").write_text(header + "".join(rows), encoding="utf-8")
            (film / "audio.tsv").write_text(cursors, encoding="utf-8")
            wav = film.parent / "game.wav"
            audio(wav, 1000)
        state = {}
        pair.check_results(self.args, self.root, state)
        self.assertEqual(set(state["audio"]), set(pair.ACTORS))
        self.assertEqual(state["audio"]["GtsrWatch"]["shots"][108]["peak"], 1000)
        (film / "frames.tsv").write_text(header + "".join(rows[:-1]), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "no frames"):
            pair.check_results(self.args, self.root, state)
        (film / "frames.tsv").write_text(header + "".join(rows), encoding="utf-8")
        (film / "audio.tsv").write_text(cursors.replace("101-0", "102-0"), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "sound clock"):
            pair.check_results(self.args, self.root, state)
        (film / "audio.tsv").write_text(cursors, encoding="utf-8")
        for rate in (48000, 44100):
            audio(wav, 1, rate)
            with self.assertRaisesRegex(ValueError, "silent|stereo PCM16"):
                pair.check_results(self.args, self.root, state)
            self.assertEqual((state["business"], state["recording"]), ("PASS", "ERROR"))

    @unittest.skipUnless(pair.WAVE_HELPER.is_file(), "optional GTMD OpenAL capture helper unavailable")
    def test_technique_audio_times_use_native_pcm_rate(self):
        import wave
        (self.root / "film").mkdir()
        for rate in (44100, 48000, 22050):
            with wave.open(str(self.root / "game.wav"), "wb") as stream:
                stream.setparams((2, 2, rate, 0, "NONE", "not compressed"))
                stream.writeframes(b"\x90\x00" * (rate * 2))
            frames = [(i, f"{i}.jpg", i * 10) for i in range(100, 100 + len(pair.TECHNIQUES))]
            (self.root / "film/audio.tsv").write_text("file\twallMs\twaveBytes\n"
                + "".join(f"{file}\t{wall}\t{44 + rate * 2}\n" for _, file, wall in frames), encoding="utf8")
            if rate == 22050:
                with self.assertRaisesRegex(ValueError, "stereo PCM16"):
                    pair.check_gun_audio(self.root, frames, True)
            else:
                result = pair.check_gun_audio(self.root, frames, True)
                self.assertEqual(result["rate"], rate)
                self.assertEqual(result["shots"][100]["fromMs"], 500)

    def test_watch_shader_changes_only_the_private_profile(self):
        import zipfile
        source = self.root / "test pack.zip"
        with zipfile.ZipFile(source, "w") as pack:
            pack.writestr("shaders/readme.txt", "fixture")
        profile = self.root / "private"
        (profile / "config").mkdir(parents=True)
        cfg = profile / "config/shaders.properties"
        cfg.write_bytes(b"unrelated=kept\r\nenableShaders=false\nshaderPack=old\n")
        result = pair.watch_shader(profile, source)
        self.assertEqual(result["sha256"], pair.host.sha(source))
        self.assertEqual(cfg.read_bytes(), b"unrelated=kept\nenableShaders=true\nshaderPack=test pack.zip\n")
        self.assertEqual((profile / "shaderpacks" / source.name).read_bytes(), source.read_bytes())

    def test_integrated_techniques_hide_info_through_the_host_restore_journal(self):
        path = self.root / "config/InGameInfoXML.cfg"
        path.parent.mkdir()
        before = b"general {\n    B:ShowHUD=true\n    B:replaceDebug=false\n}\n"
        path.write_bytes(before)
        with patch.dict("os.environ", {"GTSR_TECHNIQUE_FILM": "1"}):
            entries = pair.preparation.changes(self.root, "gtsr", client=True)
            self.assertEqual(len(entries), 2)
            self.assertEqual(Path(entries[1]["path"]), path)
            self.assertEqual(pair.preparation.forge_bytes(before, "general", entries[1]["properties"]),
                             before.replace(b"ShowHUD=true", b"ShowHUD=false"))
            self.assertEqual(len(pair.preparation.changes(self.root, "gtsr", client=False)), 1)
        with patch.dict("os.environ", {"GTSR_TECHNIQUE_FILM": ""}):
            self.assertEqual(len(pair.preparation.changes(self.root, "gtsr", client=True)), 1)
        self.assertEqual(path.read_bytes(), before)

    def test_only_recorded_private_tree_clients_hide_ingameinfo(self):
        config = Path("config/InGameInfoXML.cfg")
        original = b"general {\n    B:ShowHUD=true\n    B:replaceDebug=false\n}\n"
        source = self.root / "registered"
        (source / "mods").mkdir(parents=True)
        (source / "config").mkdir()
        (source / config).write_bytes(original)
        with pair.profiles({"_path": source}, self.root / self.args.run, self.root / "out",
                           self.args.run, [], {}, {}) as (copies, _, lock), patch.object(pair, "align_materials"), \
                patch.object(pair, "client_memory", side_effect=RuntimeError("before launch")):
            for lane, record in (("tree", False), ("tree-focus", False), ("boss", True), ("all", True),
                                 ("guns", True), ("tree-focus", True), ("tree", True)):
                self.args.lane, self.args.record = lane, record
                with self.subTest(lane=lane, record=record), self.assertRaisesRegex(RuntimeError, "before launch"):
                    pair.clients(self.args, self.root, None, 3456, {}, {}, copies, {}, lock, {})
                hide = lane in ("tree", "tree-focus") and record
                expected = original.replace(b"HUD=true", b"HUD=false") if hide else original
                for profile in copies.values():
                    self.assertEqual((profile / config).read_bytes(), expected)
            missing = copies["GtsrWatch"] / config
            missing.unlink()
            with self.assertRaisesRegex(RuntimeError, "before launch"):
                pair.clients(self.args, self.root, None, 3456, {}, {}, copies, {}, lock, {})
            self.assertFalse(missing.exists())
        self.assertEqual((source / config).read_bytes(), original)

    def mailbox(self):
        connection = pair.PairRemote({"target": "offline", "root": "/lab"})
        connection.bind_run(self.args.run)
        directory = connection.root / "runs" / self.args.run
        return pair.remote.RemoteMailbox(connection, directory, self.root, self.args.run)

    def test_receipt_retry_keeps_path_deadline_and_validation(self):
        box = self.mailbox()
        reset = SimpleNamespace(returncode=255, stderr="Connection reset by peer")
        for name in ("ready.json", "closed.json", "server/report.json", "server/court.json"):
            found = SimpleNamespace(returncode=0, stdout='{"runId":"' + self.args.run + '"}')
            with patch.object(pair.remote.Remote, "ssh", side_effect=[reset, found]) as ssh, \
                    patch.object(pair.time, "monotonic", side_effect=[10, 12, 13]), patch.object(pair.time, "sleep"):
                self.assertEqual(box.read(name), {"runId": self.args.run})
                self.assertEqual(ssh.call_count, 2)
                self.assertEqual(ssh.call_args_list[0].args, ssh.call_args_list[1].args)
                self.assertEqual(ssh.call_args.kwargs["timeout"], 9)
        for replies, error in (([reset] * 4, RuntimeError),
                               ([reset, SimpleNamespace(returncode=0, stdout='{"runId":"other"}')], ValueError)):
            with patch.object(pair.remote.Remote, "ssh", side_effect=replies) as ssh, \
                    patch.object(pair.time, "sleep"), self.assertRaises(error):
                box.read("ready.json")
            self.assertEqual(ssh.call_count, len(replies))
        with patch.object(pair.remote.Remote, "ssh", side_effect=[reset, reset, found]) as ssh, \
                patch.object(pair.time, "monotonic", side_effect=[10, 12, 13, 15, 17]), patch.object(pair.time, "sleep"):
            self.assertEqual(box.read("server/court.json"), {"runId": self.args.run})
            self.assertEqual([call.kwargs["timeout"] for call in ssh.call_args_list], [12, 9, 5])
            self.assertEqual(len({tuple(call.args[0]) for call in ssh.call_args_list}), 1)

    def test_no_retry_on_wrong_path_mutation_auth_or_exhausted_budget(self):
        box = self.mailbox()
        path = str(box.directory / "ready.json")
        for cmd, message, elapsed in ((["mv", "--", path], "broken pipe", 0),
                                      (["cat", "--", path + ".tmp"], "broken pipe", 0),
                                      (["cat", "--", path.replace(self.args.run, str(uuid.uuid4()))], "broken pipe", 0),
                                      (["cat", "--", path], "Permission denied", 0),
                                      (["cat", "--", path], "broken pipe", 11.1)):
            result = SimpleNamespace(returncode=255, stderr=message)
            with patch.object(pair.remote.Remote, "ssh", return_value=result) as ssh, \
                    patch.object(pair.time, "monotonic", side_effect=[0, elapsed]), patch.object(pair.time, "sleep") as pause:
                self.assertIs(box.remote.ssh(cmd, check=False, timeout=12), result)
                ssh.assert_called_once()
                pause.assert_not_called()

    def test_transient_missing_receipt_still_requires_both_heaps(self):
        responses = [SimpleNamespace(returncode=255, stderr="Connection closed"), SimpleNamespace(returncode=1),
                     SimpleNamespace(returncode=1)]
        budget = pair.host.required_memory(2)
        with patch.object(pair.remote.Remote, "ssh", side_effect=responses), patch.object(pair.time, "sleep"), \
                patch.object(pair.host, "available_memory", side_effect=[budget - 1, budget, budget - 1]), \
                self.assertRaisesRegex(RuntimeError, "2 JVM"):
            pair.client_memory(self.mailbox(), self.root / "lease.json")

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

        def launch(stack, args, spec, actor, profile, output, port, processes, cleanup, *, command_for):
            self.assertIs(command_for, pair.client_command)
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

    def test_tree_server_requires_both_flanks_in_court_result(self):
        task = "prosperity.royal_court"
        row = dict(id=task, status="PASS", details={"flankLanes": 2})
        case = dict(requested=task, outcome="PASS", results=[row])
        pair.check_tree_server(case)
        for bad in ([], [row, row], [dict(row, id="other")], [dict(row, status="FAIL")],
                    [dict(row, details={})], [dict(row, details={"flankLanes": 1})]):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                pair.check_tree_server(dict(case, results=bad))

    def test_tree_watch_aim_precedes_its_own_cast_impact(self):
        reports = self.receipts("tree")
        aim = reports["GtsrWatch"]["step-84"]
        for bad in (dict(aimSkill=8), dict(aimTick=0), dict(aimTick=19), dict(aimTick=True),
                    dict(skill=4, aimSkill=4, aimTick=14), dict(focusProgress=.89), dict(focusProgress=True),
                    dict(focusing=1), dict(particleSetting=1), dict(weapon="QLZ04"), dict(shotSerial=1),
                    dict(shotSerial=False)):
            with self.subTest(bad=bad), patch.dict(aim, bad), self.assertRaisesRegex(ValueError, "step-84"):
                pair.check_pair(reports, self.args.run, "tree")
        aim.update(skill=4, aimSkill=4, aimTick=13)
        pair.check_pair(reports, self.args.run, "tree")

    def test_royal_route_needs_all_seals_and_observed_phases(self):
        pair.check_pair(self.receipts("tree"), self.args.run, "tree")
        for actor, n, key, bad in (("server", 70, "layout", 3), ("server", 80, "cleared", False),
                                   ("server", 76, "remaining", 15), ("server", 73, "entryRadius", 11),
                                   ("GtsrWatch", 83, "layers", 40), ("GtsrPilot", 85, "skill", 0),
                                   ("server", 86, "crowns", 2), ("GtsrWatch", 86, "clicked", 8),
                                   ("GtsrWatch", 87, "returnMs", None), ("GtsrPilot", 87, "room", 7),
                                   ("server", 86, "stacks", [1]*8+[0])):
            rows = self.receipts("tree")
            rows[actor][f"step-{n}"][key] = bad
            with self.subTest(actor=actor, n=n, key=key), self.assertRaises(ValueError):
                pair.check_pair(rows, self.args.run, "tree")

    def test_tree_return_needs_rejoin_death_and_unchanged_vault(self):
        for actor, n, key, bad in (("server", 88, "rejoined", False), ("GtsrWatch", 88, "rejoined", 1),
                                   ("server", 88, "disconnected", False), ("GtsrPilot", 90, "opened", 8),
                                   ("server", 89, "atRespawn", [78, -2.5, 50, 5.5, 20]),
                                   ("server", 89, "died", "GtsrWatch"), ("server", 89, "respawned", False),
                                   ("server", 89, "atRespawn", [0, 1, 2, 3]), ("server", 89, "atRespawn", "12345"),
                                   ("server", 89, "atRespawn", [0, 1, None, 3, 20]),
                                   ("server", 89, "atRespawn", [0, 1, 2, 3, 0]),
                                   ("GtsrPilot", 89, "respawns", True), ("GtsrPilot", 89, "respawns", 0),
                                   ("GtsrWatch", 89, "respawns", 1), ("server", 90, "emptyVault", 8),
                                   ("server", 90, "credited", 1), ("server", 90, "crowns", 2),
                                   ("server", 90, "crowns", True), ("server", 90, "crowns", None),
                                   ("GtsrPilot", 90, "sceneCleared", False),
                                   ("GtsrWatch", 90, "sceneCleared", None)):
            reports = self.receipts("tree")
            reports[actor][f"step-{n}"][key] = bad
            with self.subTest(actor=actor, n=n, key=key, bad=bad), self.assertRaisesRegex(ValueError, f"step-{n}"):
                pair.check_pair(reports, self.args.run, "tree")
        for actor in ("server", *pair.ACTORS):
            reports = self.receipts("tree")
            del reports[actor]["step-88"]
            with self.subTest(actor=actor), self.assertRaisesRegex(ValueError, "step-88"):
                pair.check_pair(reports, self.args.run, "tree")

    def test_tree_focus_requires_distinct_route_light_and_same_battle_evidence(self):
        with patch.object(pair, "serve", side_effect=lambda args: pair.common_flags(args, self.root, self.root)):
            flags = pair.main(["--serve", "--lane", "tree-focus"])
        self.assertIn("-Dgtsr.testlab.raid.lane=tree-focus", flags)
        reports = self.receipts("tree-focus")
        pair.check_pair(reports, self.args.run, "tree-focus")
        with self.assertRaisesRegex(ValueError, "missing tree steps"):
            pair.check_pair(reports, self.args.run, "tree")
        with self.assertRaisesRegex(ValueError, "missing tree-focus steps"):
            pair.check_pair(self.receipts("tree"), self.args.run, "tree-focus")
        for actor, step, key, bad in (
                ("server", 70, "blockLight", -1), ("GtsrWatch", 81, "blockLight", 16),
                ("GtsrPilot", 70, "blockLight", False), ("GtsrPilot", 81, "nightVision", True),
                ("GtsrWatch", 70, "nightVision", 1), ("GtsrWatch", 90, "nightVision", False),
                *((actor, 90, "blockLight", 8) for actor in reports),
                ("GtsrWatch", 84, "shotSerial", 1), ("server", 83, "phase", 1),
                ("GtsrWatch", 86, "clicked", 8), ("server", 90, "emptyVault", 8), ("server", 90, "crowns", 2)):
            with self.subTest(actor=actor, step=step, key=key), \
                    patch.dict(reports[actor][f"step-{step}"], {key: bad}), self.assertRaises(ValueError):
                pair.check_pair(reports, self.args.run, "tree-focus")

    def test_tree_focus_film_requires_only_the_seven_stations_and_battle_steps(self):
        from PIL import Image

        self.args.lane, self.args.record = "tree-focus", True
        header = "clip\tstep\tms\ttick\tfile\tgain\twallMs\n"
        rows = [f"{n}\t{n}\t0\t{n}\t{n}-0.jpg\t0\t{n*1000}\n" for n in (70, 81, 82, 83, 84, 85, 86)]
        for actor, report in self.receipts("tree-focus").items():
            pair.host.write(self.root / actor / "report.json", dict(report, recording="DRAINED"))
            if actor == "server":
                continue
            film = self.root / actor / "film"
            film.mkdir()
            for n in (70, 81, 82, 83, 84, 85, 86, 90):
                Image.new("RGB", (960, 540)).save(film / f"{n}-0.jpg")
            (film / "frames.tsv").write_text(header + "".join(rows), encoding="utf-8")
        state = {}
        with patch.object(pair, "check_aim_frame", return_value="sample") as aim:
            pair.check_results(self.args, self.root, state)
            aim.assert_called_once_with(self.root / "GtsrWatch")
            self.assertEqual(state["recording"], "PASS")
            for bad in (rows[1:], rows[:1]+rows[2:], rows[:-1], rows+[rows[-1].replace("86", "90")]):
                (film / "frames.tsv").write_text(header + "".join(bad), encoding="utf-8")
                with self.assertRaises(ValueError):
                    pair.check_results(self.args, self.root, state)
                self.assertEqual((state["business"], state["recording"]), ("PASS", "ERROR"))

    def test_tree_film_is_checked_separately_after_gameplay(self):
        from PIL import Image

        self.args.lane, self.args.record = "tree", False
        receipts = self.receipts("tree")
        for name, receipt in receipts.items():
            pair.host.write(self.root / name / "report.json", receipt)
        state = {}
        aim = self.root / "GtsrWatch" / "aim-84.png"
        shot = Image.new("RGB", (1280, 720))
        shot.paste("red", (0, 0, 100, 100))
        shot.save(aim.with_name("step-84.png"))
        for bad in (None, b"broken", Image.new("RGB", shot.size), shot, shot.resize((960, 540))):
            if isinstance(bad, bytes):
                aim.write_bytes(bad)
            elif bad is not None:
                bad.save(aim)
            with self.assertRaisesRegex(ValueError, "aim-84.png"):
                pair.check_results(self.args, self.root, state)
        shot.paste("blue", (0, 0, 100, 100))
        shot.save(aim)
        pair.check_results(self.args, self.root, state)
        self.assertEqual(state["aimSha256"], pair.host.sha(aim))
        self.assertNotIn("recording", state)

        self.args.record = True
        Image.new("RGB", (960, 540)).save(self.root / "sample.jpg")
        jpeg = (self.root / "sample.jpg").read_bytes()
        header = "clip\tstep\tms\ttick\tfile\tgain\twallMs\n"
        rows = [f"{n}\t{n}\t0\t{n}\t{n}-0.jpg\t0\t{n*1000}\n" for n in range(70, 88)]
        for actor in pair.ACTORS:
            film = self.root / actor / "film"
            film.mkdir()
            (film / "frames.tsv").write_text(header + "".join(rows), encoding="utf-8")
            for n in range(70, 88):
                (film / f"{n}-0.jpg").write_bytes(jpeg)
            pair.host.write(film.parent / "report.json", dict(receipts[actor], recording="DRAINED"))
        pair.check_results(self.args, self.root, state)
        self.assertEqual((state["business"], state["recording"]), ("PASS", "PASS"))
        for actor in pair.ACTORS:
            for status in (None, "WRITE_ERROR", "DRAIN_TIMEOUT", "INTERRUPTED"):
                receipt = dict(receipts[actor], recording=status) if status else receipts[actor]
                pair.host.write(self.root / actor / "report.json", receipt)
                with self.subTest(actor=actor, status=status), self.assertRaisesRegex(ValueError, actor):
                    pair.check_results(self.args, self.root, state)
                self.assertEqual((state["business"], state["recording"]), ("PASS", "ERROR"))
            pair.host.write(self.root / actor / "report.json", dict(receipts[actor], recording="DRAINED"))
        (film / "88-0.jpg").write_bytes(jpeg)
        for bad in (rows[1:], rows[:-1], rows[:11]+rows[12:], rows+[rows[-1]], rows+[rows[-1].replace("87", "88")],
                    [rows[0].replace("70-0.jpg", "../70-0.jpg")]+rows[1:]):
            (film / "frames.tsv").write_text(header + "".join(bad), encoding="utf-8")
            with self.assertRaises(ValueError):
                pair.check_results(self.args, self.root, state)
        (film / "70-200.jpg").write_bytes(jpeg)
        for bad in ([rows[0], "70\t70\t200\t71\t70-200.jpg\t0\t69999\n", *rows[1:]],
                    [rows[0], rows[1].replace("71000", "69999"), *rows[2:]],
                    [rows[0], rows[1].replace("71000", "70000"), *rows[2:]]):
            (film / "frames.tsv").write_text(header + "".join(bad), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "wall clock"):
                pair.check_results(self.args, self.root, state)
        (film / "frames.tsv").write_text(header + "".join(rows), encoding="utf-8")
        jpg = film / "86-0.jpg"
        for size, fmt in (((1, 1), "JPEG"), ((960, 540), "PNG")):
            Image.new("RGB", size).save(jpg, fmt)
            with self.assertRaisesRegex(ValueError, "86-0.jpg"):
                pair.check_results(self.args, self.root, state)
        jpg.write_bytes(jpeg[:-32])
        with self.assertRaisesRegex(ValueError, "unreadable frame 86-0.jpg"):
            pair.check_results(self.args, self.root, state)
        self.assertEqual((state["business"], state["recording"]), ("PASS", "ERROR"))
        jpg.write_bytes(b"")
        for exists in (True, False):
            if not exists:
                jpg.unlink()
            with self.assertRaisesRegex(ValueError, "86-0.jpg"):
                pair.check_results(self.args, self.root, state)

    def receipts(self, lane):
        if lane == "tree-focus":
            reports = self.receipts("tree")
            for name, data in reports.items():
                for n in (*range(71, 81), 87, 88, 89):
                    del data[f"step-{n}"]
                data["step-81"].update(remaining=32)
                for n, light in ((70, 0), (81, 15), (90, 9)):
                    data[f"step-{n}"]["blockLight"] = light
                    if name != "server":
                        data[f"step-{n}"]["nightVision"] = name == "GtsrWatch"
            return reports
        reports = {}
        for tick, actor in enumerate(("server", *pair.ACTORS), 1):
            data = {"runId": self.args.run, "actor": actor, "ok": True, "step": 255,
                    "step-1": dict(trackedPeer=True, rangeFloor=True), "step-255": {}, "tgregworks.ids": {str(i): i for i in range(18)}}
            if actor == "server":
                data["step-1"]["worldSeed"] = pair.RANGE_SEED
            reports[actor] = data
            if lane not in ("boss", "tree"):
                for n in range(100, 117):
                    data[f"step-{n}"] = dict(stage=str(n), serial=n, shots=n % 2, magazine=1, reserve=2,
                                              mode=0, target=n + 20, hpAfter=900, shotAge=tick)
                for n, mode, shots, mag, stock, refund in (
                        (104, 0, 0, 12, 48, None), (105, 0, 1, 11, 48, None),
                        (106, 1, 0, 12, 47, 59), (107, 2, 0, 8, 51, 59),
                        (108, 2, 2, 6, 51, None), (109, 0, 0, 12, 45, 57)):
                    data[f"step-{n}"].update(shots=shots, magazine=mag, reserve=stock, mode=mode, refunded=refund)
                data["step-108"]["drumTicks"] = 4
            if lane not in ("guns", "tree"):
                for n in (*range(10, 43), *range(50, 65)):
                    data[f"step-{n}"] = dict(world=42, pilot=[42], watch=[42], stage=str(n), site="site",
                                              entity=11, kind="boss", uuid="body", state=2, phase=1, skill=tick,
                                              hp=100000, max=100000, layers=100, binding="battle")
                data["step-32"].update(nativeRays=True, glassIntact=True, scar=True, before=500000, after=450000,
                                       hp=450000, max=500000, layers=450)
                for n in (13, 23):
                    data[f"step-{n}"].update(spawn=[-3, 50, 5], atRespawn=[42, -2.5, 50, 5.5, 20])
                    data[f"step-{n + 1}"]["escapeDimension"] = 0
                for n, maximum, samples in (
                        (51, 160000, [(1, 770.22595, 1), (36, 27693.13477, 28), (36, 27693.13477, 28)]),
                        (56, 100000, [(1, 481.76443, 1), (34, 16346.99023, 17), (39, 18750.8125, 19)]),
                        (61, 240000, [(1, 1200.995, 2), (32, 38400.83984, 39), (25, 30000.875, 31)])):
                    age, hp, layers = samples[tick - 1]
                    data[f"step-{n}"].update(state=1, revivalTicks=age, hp=hp, max=maximum, layers=layers)
                for n in (54, 59, 64):
                    data[f"step-{n}"].update(departedEntity=11, entity=-1, scene=False, layers=0)
        if lane == "tree":
            for r in reports.values():
                for n in range(70, 87):
                    r[f"step-{n}"] = dict(layout=4, cleared=True, skill=3, phase=n-81, layers=(86-n)*60)
                r["step-87"] = dict(room=8, returnMs=150)
            for n, remaining in enumerate((29, 25, 20, 16, 13, 9, 4, 0), 73):
                reports["server"][f"step-{n}"].update(remaining=remaining, entryRadius=9.5)
            reports["GtsrWatch"]["step-84"].update(skill=9, aimSkill=9, aimTick=18, focusProgress=.9,
                                                 focusing=True, particleSetting=2, weapon="T20", shotSerial=0)
            reports["server"]["step-86"].update(crowns=1, credited=2, gate=True, unsealed=9, stacks=[3]*9)
            reports["GtsrWatch"]["step-86"]["clicked"] = 9
            reports["server"]["step-88"] = dict(rejoined=True, disconnected=True)
            reports["server"]["step-89"] = dict(died="GtsrPilot", respawned=True, atRespawn=[0, -2.5, 50, 5.5, 20])
            reports["server"]["step-90"] = dict(emptyVault=9, credited=2, crowns=1)
            for actor in pair.ACTORS:
                reports[actor]["step-88"] = dict(rejoined=True) if actor == "GtsrWatch" else {}
                reports[actor]["step-89"] = dict(respawns=int(actor == "GtsrPilot"))
                reports[actor]["step-90"] = dict(sceneCleared=True, opened=9)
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
                ("server", 32, "scar", False), ("server", 32, "after", 500000),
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
