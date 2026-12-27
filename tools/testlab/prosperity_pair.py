"""Two offline, private Windows Forge clients against the registered GTSR Linux TestLab.

python -B -X utf8 tools/testlab/prosperity_pair.py --bundle bundle.json --evidence build/raid --execute
Read-only offline use: prosperity_pair.py compare-materials first.cfg second.cfg
Without --execute, validate the local launch inputs only. Evidence goes in <evidence>/<run UUID>.
"""
from __future__ import annotations

import argparse
from array import array
from contextlib import ExitStack, contextmanager
import csv
from functools import cache
import hashlib
import importlib.util
import json
import math
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import time
import uuid
import zipfile


SCRIPT = Path(__file__).resolve()


def material_ids(data):
    """Return the line span and integers of the exact Forge materials.material-id section."""
    stack, span, ids = [], None, {}
    for index, raw in enumerate(data.splitlines()):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line == "}":
            if not stack:
                raise ValueError("Unexpected closing brace in TGregworks")
            if stack == ["materials", "material-id"]:
                if span is not None or not ids:
                    raise ValueError("Duplicate or empty TGregworks material-id category")
                span = (start, index)
            stack.pop()
        elif stack == ["materials", "material-id"]:
            match = re.fullmatch(r'I:(?:"([^"]+)"|([\w.-]+))\s*=\s*(\d+)', line)
            if not match:
                raise ValueError("Non-integer material-id entry in TGregworks: " + line)
            key = match[1] or match[2]
            if key in ids:
                raise ValueError("Duplicate material name: " + key)
            ids[key] = int(match[3])
        elif line.endswith("{"):
            stack.append(line[:-1].strip().strip('"'))
            start = index + 1
    if stack or not span:
        raise ValueError("Missing or incomplete materials.material-id in TGregworks")
    return span, ids


def compare_materials(argv):
    """Read two snapshots only. Resolve both saved part IDs against the complete opposite table."""
    args = argparse.ArgumentParser(description="Read two local TGregworks snapshots without staging or synchronizing.")
    args.add_argument("first", type=Path)
    args.add_argument("second", type=Path)
    files = args.parse_args(argv)

    def load(path):
        if path.drive.startswith("\\\\") or not path.is_file():
            args.error(f"Expected a local file: {path}")
        try:
            return material_ids(path.read_text(encoding="utf-8-sig"))[1]
        except (OSError, ValueError) as exc:
            args.error(f"{path}: {exc}")

    def reverse(ids):
        names = {}
        for name in sorted(ids):
            # TGregRegistry picks the next available number at registration for an unassigned zero.
            if ids[name] > 0:
                names.setdefault(ids[name], []).append(name)
        return names

    def risk(name, source, destination, number):
        if not number:
            return "no-source-id"
        if len(source[number]) > 1 or len(destination.get(number, [])) > 1:
            return "ambiguous"
        if number not in destination:
            return "unmapped"
        return "same" if destination[number] == [name] else "material-change"

    first, second = load(files.first), load(files.second)
    left, right = reverse(first), reverse(second)
    catalog = SCRIPT.parents[2] / "src/main/resources/assets/gtsr/isotope/materials.json"
    try:
        metals = json.loads(catalog.read_bytes())["metals"]
        codes = {metal["name"]: metal["id"] for metal in metals}
        if not codes or len(codes) != len(metals):
            args.error(f"{catalog}: missing or repeated material names")
    except (OSError, ValueError, KeyError, TypeError) as exc:
        args.error(f"{catalog}: {exc}")
    duplicates = {side: {i: names for i, names in index.items() if len(names) > 1}
                  for side, index in (("first", left), ("second", right))}
    risks, rows = 0, []
    for name in [*codes, *sorted((first.keys() | second.keys()) - codes.keys())]:
        a, b = first.get(name), second.get(name)
        issues = []
        if a is None:
            issues.append("missing-first")
        elif a == 0:
            issues.append("auto-first")
        if b is None:
            issues.append("missing-second")
        elif b == 0:
            issues.append("auto-second")
        if a and b and a != b:
            issues.append("moved")
        if a in duplicates["first"] or b in duplicates["second"]:
            issues.append("duplicate")
        if not issues and name not in codes:
            continue
        risks += bool(issues)
        rows.append(dict(name=name, werkstoff=codes.get(name), first=a, second=b, issues=issues,
                         firstInSecond=right.get(a, []), secondInFirst=left.get(b, []),
                         firstToolOnSecond=risk(name, left, right, a), secondToolOnFirst=risk(name, right, left, b)))
    print(json.dumps(dict(status="RISK" if risks else "MATCH", affected=risks, duplicates=duplicates, rows=rows,
                          note="Saved tool parts may change material if their ID names another material. "
                               "Zero requests automatic assignment and does not pin a part. "
                               "An absent or shared ID cannot identify the original part reliably. "
                               "This compares config entries only, not runtime registrations."),
                     ensure_ascii=False, indent=2))
    return int(bool(risks))


# This branch runs before any TestLab import. The uploaded worker still needs only this file.
if __name__ == "__main__" and sys.argv[1:2] == ["compare-materials"]:
    raise SystemExit(compare_materials(sys.argv[2:]))


# The run-scoped Linux worker is uploaded under <testlab>/runs/<uuid>/.
WORKSPACE = SCRIPT.parents[2] / "code" if SCRIPT.parent.parent.name == "runs" else SCRIPT.parents[3]
sys.path.insert(0, str(WORKSPACE / "tools/testlab"))
import client_qa
import host
import preparation
import remote
from remote import require


ACTORS = {name: str(uuid.UUID(bytes=hashlib.md5(("OfflinePlayer:" + name).encode()).digest(), version=3))
          for name in ("GtsrPilot", "GtsrWatch")}
TGREG = "config/TGregworks.cfg"
STARTUP = 600
TREE_STEPS = {"tree": range(70, 91), "tree-focus": (70, *range(81, 87), 90)}
FIRE_STEPS = (101, 103, 105, 108, 111, 113, 115)
WAVE_HELPER = WORKSPACE / "GT-Monolithic-Dominion/tools/test-client/av_capture/wave_output.py"
PAIR_LANES = ("all", "guns", "boss", "techniques", "verdict", *TREE_STEPS)
# The worker is uploaded as a single script. Only the Windows verifier needs the local test fixture.
if SCRIPT.parent.parent.name != "runs":
    sys.path.insert(0, str(SCRIPT.parent))
    import technique_cases as cases

# Exact role-specific pilot hits and signature cues for the original nine casts.
TECHNIQUES = (
    ("F1", "dc-02", 1, 1, ((40, 40, 39), (58, 58, 20), (60, 60, 4), (80, 80, 4), (100, 100, 4)),
     ("colossus.lock", "colossus.bedrock")),
    ("F3", "dc-02", 2, 1, ((40, 70, 48),), ("colossus.charge", "colossus.jet")),
    ("F11", "dc-02", 11, 4, ((108, 108, 82), (130, 130, 32)), ("colossus.upheaval", "colossus.bedrock")),
    ("H2", "dc-08", 2, 1, ((40, 40, 30),), ("hive.release", "hive.vesicle")),
    ("K3", "dc-10", 8, 2, ((40, 40, 24), (88, 88, 20)), ("king.weight", "king.throne.hit_4")),
    ("K11", "dc-10", 10, 4, ((104, 104, 24), (216, 216, 62)), ("king.verdict.stamp", "king.verdict.final")),
    ("M4", "do-02", 4, 1, ((48, 48, 64),), ("entity.do-02.impact", "entity.do-02.blade")),
    ("C4", "do-01", 4, 2, ((58, 92, 144),), ("entity.do-01.rift_storm", "entity.do-01.shale")),
    ("C11", "do-01", 11, 4, ((108, 108, 180),), ("entity.do-01.hush", "entity.do-01.sentence")),
    ("C11-side", "do-01", 11, 4, ((108, 108, 180),), ("entity.do-01.hush", "entity.do-01.sentence")),
)
SIGNATURES = TECHNIQUES
if SCRIPT.parent.parent.name != "runs":
    TECHNIQUES = cases.select("", SIGNATURES)
# Reproduces late GT ore generation at the 37-block radiation target on an ordinary stone floor.
RANGE_SEED = "-2335762560064843289"


class PairRemote(remote.Remote):
    """Retry interrupted mailbox reads within their original deadline. Never replay a command with side effects."""
    receipt_paths = ()

    def bind_run(self, run):
        root = self.root / "runs" / remote.exact_id(run)
        self.receipt_paths = {str(root / name) for name in (
            "ready.json", "closed.json", "server/report.json", "server/court.json")}

    def ssh(self, command_args, **options):
        if (options.get("check") is not False or options.get("timeout") != 12 or len(command_args) != 3
                or command_args[:2] != ["cat", "--"] or command_args[2] not in self.receipt_paths):
            return super().ssh(command_args, **options)
        deadline = time.monotonic() + options["timeout"]
        result = super().ssh(command_args, **options)
        for delay in (1, 2, 3):
            if (result.returncode != 255 or not re.search(
                    r"connection (closed|reset|timed out)|broken pipe", result.stderr or "", re.I)
                    or time.monotonic() + delay >= deadline):
                break
            print("Interrupted TestLab receipt read, retrying same path", file=sys.stderr, flush=True)
            time.sleep(delay)
            options["timeout"] = deadline - time.monotonic()
            if options["timeout"] <= 0:
                break
            result = super().ssh(command_args, **options)
        return result


def align_materials(path, server, output):
    original = path.read_bytes().decode("utf-8")
    (start, end), before = material_ids(original)
    require(server and all(re.fullmatch(r"[\w.-]+", key) and type(v) is int and v >= 0
                           for key, v in server.items()), "Malformed server material map")
    lines = original.splitlines(keepends=True)
    newline = "\r\n" if lines[start - 1].endswith("\r\n") else "\n"
    lines[start:end] = [f"        I:{key}={value}{newline}" for key, value in server.items()]
    path.write_bytes("".join(lines).encode("utf-8"))
    _, after = material_ids(path.read_text(encoding="utf-8"))
    delta = {key: {"before": before.get(key), "after": after.get(key)}
             for key in sorted(before.keys() | after.keys()) if before.get(key) != after.get(key)}
    host.write(output / "material-ids.json", {"changes": delta, "merged": after, "sha256": host.sha(path)})
    require(after == server, "TGregworks material-ID mismatch after isolated merge")


def stage(source, profile, artifacts, replaced, server, music, master=1.0):
    """Copy runtime inputs only. No links, accounts, player data, logs, or existing worlds."""
    profile.mkdir()
    directories = ["config", "mods", "scripts", "falsepattern"]
    directories += ["libraries"] if server else ["resourcepacks"]
    for name in directories:
        folder = host.unredirected(source / name)
        if not folder.exists():
            continue
        for rel, entry in preparation.config_files(folder).items():
            if entry in replaced:
                continue
            target = profile / name / rel
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(entry, target)
    if server:
        for name in ("java9args.txt", "lwjgl3ify-forgePatches.jar", "minecraft_server.1.7.10.jar",
                     "forge-1.7.10-10.13.4.1614-1.7.10-universal.jar", "eula.txt"):
            shutil.copy2(host.unredirected(source / name), profile / name)
    for row in artifacts:
        target = profile / "mods" / Path(row["path"]).name
        require(not target.exists(), "Candidate JAR filename collision: " + target.name)
        shutil.copy2(row["path"], target)
        require(host.sha(target) == row["sha256"], "Staged JAR mismatch: " + target.name)
    for change in preparation.changes(profile, "gtsr", client=not server):
        path = host.unredirected(change["path"])
        require(path.is_relative_to(profile / "config"), "Unexpected preparation path")
        preparation.apply_config(path, change, path.read_bytes() if path.is_file() else None)
    require(host.configuration(profile, "gtsr")["enabled"], "GTSR TestLab opt-in failed")
    (profile / "tmp").mkdir()
    if not server:
        for name in ("Roaming", "Local"):
            (profile / "AppData" / name).mkdir(parents=True)
        # Keep the local map out of the shot while preserving vanilla HUD and the boss bar.
        maps = profile / "journeymap/config/5.2"
        maps.mkdir(parents=True, exist_ok=True)
        for key in ("minimap", "minimap2"):
            (maps / f"journeymap.{key}.config").write_text('{"enabled": false}\n', encoding="ascii")
        # 1.7.10 stores (degrees - 70) / 40 in options.txt.
        (profile / "options.txt").write_text(
            "fullscreen:false\npauseOnLostFocus:false\nguiScale:2\nlang:zh_CN\nrenderDistance:5\n"
            f"fov:0.0\nmaxFps:30\nenableVsync:false\nsoundCategory_master:{master}\nsoundCategory_music:{int(music)}.0\n",
            encoding="ascii")


@contextmanager
def lease(item, private, output, run, active, cleanup):
    source = item["_path"]
    try:
        with host.lease(source, run, output, lambda: active() or private.exists()) as owned:
            yield owned
    finally:
        cleanup["leaseReleased"] = not (source / ".testlab-host/lease.json").exists() and not host.recovery_pending(item)
    require(cleanup["leaseReleased"], "Registered TestLab lease or pending recovery remains")


@contextmanager
def profiles(item, private, output, run, artifacts, children, cleanup, *, server=False, music=True, master=1.0):
    source = item["_path"]
    private = host.unredirected(private)
    require(not private.exists() and not host.recovery_pending(item), "Profile exists or recovery is pending")
    active = lambda: any(p.poll() is None for p in children.values())
    marker = private / "owner.json"
    with lease(item, private, output, run, active, cleanup) as (owner, lock):
        require(not host.recovery_pending(item), "Recovery pending on registered TestLab")
        ids = {row["modId"] for row in artifacts}
        replaced = {Path(row["path"]) for row in host.inventory(source / "mods") if row["modId"] in ids}
        protected = replaced | {source / name for name in (
            TGREG, "config/gtsr/gtsr.cfg", "server.properties", "whitelist.json", "ops.json", "options.txt")}

        def hashes():
            return {str(p.relative_to(source)): host.sha(p) if p.is_file() else None for p in protected}

        before = hashes()
        host.write(output / "baseline.json", before)
        private.mkdir(parents=True)
        host.write(marker, {"runId": run})
        try:
            names = ["dedicated"] if server else ACTORS
            copies = {name: private / name for name in names}
            for folder in copies.values():
                stage(source, folder, artifacts, replaced, server, music, master)
            yield copies, owner, lock
        finally:
            require(not active() and host.unredirected(private) == private
                    and host.read(host.unredirected(marker)) == {"runId": run},
                    "Live JVM or lost private directory ownership. Retain profile and lease", RuntimeError)
            shutil.rmtree(private)
            cleanup.update(privateDeleted=not private.exists(), baselineUnchanged=before == hashes())
            require(all(cleanup[k] for k in ("privateDeleted", "baselineUnchanged")), "TestLab cleanup failed")


def common_flags(args, output, profile):
    return ["-Xmx4G", f"-Djava.io.tmpdir={profile / 'tmp'}", f"-Duser.home={profile}",
            *(["-Dgtsr.testlab.raid.journey=true"] if getattr(args, "journey", False) else []),
            f"-Dgtsr.testlab.raid.run={args.run}", f"-Dgtsr.testlab.raid.receipts={output}",
            f"-Dgtsr.testlab.raid.lane={args.lane}", f"-Dgtsr.testlab.raid.takes={getattr(args, 'takes', '')}", "-Dmiaotest.host.enabled=true",
            "-Dmiaotest.host.module=gtsr", "-Dmiaotest.host.profile=prosperity.raid",
            f"-Dmiaotest.host.runId={args.run}", f"-Dmiaotest.host.receiptDir={output}",
            f"-Dmiaotest.host.timeoutMillis={args.timeout * 1000}"]


def server_settings(source, root, world, *, court=False):
    props = host.properties(source / "server.properties")
    if court:
        props["view-distance"] = "3"
    port = int(props["server-port"])
    require(1024 < port <= 65535, "Invalid registered server port")
    props.update({"level-name": world.name, "level-seed": RANGE_SEED, "online-mode": "false", "server-ip": "127.0.0.1",
                  "enable-rcon": "false", "enable-query": "false", "white-list": "true",
                  "gamemode": "0", "force-gamemode": "true", "hardcore": "false", "max-players": "2",
                  "spawn-protection": "0", "snooper-enabled": "false", "resource-pack": "", "texture-pack": ""})
    (root / "server.properties").write_text("".join(f"{k}={v}\n" for k, v in props.items()), encoding="utf-8")
    host.write(root / "ops.json", [])
    host.write(root / "whitelist.json", [{"name": name, "uuid": uid} for name, uid in ACTORS.items()])
    return port


def stopped(lock, run):
    return (lock.parent / f"stop-{run}.json").exists()


def server_process(args, directory, item, copies, owner, lock, children, state):
    root, output = copies["dedicated"], directory / "server"
    native = args.lane == "tree-server"
    if native:
        for change in preparation.changes(root, "gtsr", physical=True):
            path = host.unredirected(change["path"])
            require(path.is_relative_to(root / "config"), "Unexpected server preparation path")
            preparation.apply_config(path, change, path.read_bytes() if path.is_file() else None)
    world = client_qa.create_world(root, args.run)
    port = server_settings(item["_path"], root, world, court=native)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
    command = [str(host.require_java26(item["server_java"])), "-Xms1G", *common_flags(args, output, root),
               "-Djava.awt.headless=true", "-Duser.language=en", "-Dmiaotest.host.environment=true",
               f"-Dmiaotest.host.worldPath={world}", f"-Dgtsr.testlab.raid.world={world}",
               "@java9args.txt", "-jar", "lwjgl3ify-forgePatches.jar", "nogui"]
    if getattr(args, "sample_server", False):
        command.insert(1, "-Dgtsr.testlab.raid.sampleTicks=true")
    if native:
        # This dedicated-only run uses the ordinary command queue. No TCP actors or raid step driver.
        command = [flag for flag in command if not flag.startswith("-Dgtsr.testlab.raid.")]
    path = output / "stdout.log"
    with path.open("wb") as log, path.open("rb") as reader:
        state["availableBytes"] = host.require_memory()
        proc = children["server"] = subprocess.Popen(command, cwd=root, stdin=subprocess.PIPE,
                                                      stdout=log, stderr=subprocess.STDOUT)
        try:
            owner["child"] = state["identity"] = host.identity(proc.pid)
            require(owner["child"], "Linux JVM exited before identification")
            host.write(lock, owner)
            ready, until = False, time.monotonic() + STARTUP
            while time.monotonic() < until:
                if (directory / "stop.json").is_file():
                    require(host.read(directory / "stop.json") == {"runId": args.run}, "Wrong stop UUID")
                    return
                require(not stopped(lock, args.run), "Linux lease cancellation requested")
                require(proc.poll() is None, "Dedicated server JVM exited early")
                if ready and native:
                    result = world / "gtsr-testlab/latest.json"
                    if result.is_file() and not (output / "court.json").exists():
                        try:
                            receipt = host.read(result)
                        except json.JSONDecodeError:
                            continue
                        if receipt.get("state") != "RUNNING":
                            host.write(output / "court.json", {"runId": args.run, "business": receipt})
                if not ready:
                    line = reader.readline()
                    if b"/fml confirm" in line:
                        raise RuntimeError("Dedicated server waiting for /fml confirm")
                    if b"Done (" in line:
                        if native:
                            proc.stdin.write(b"gtsrtest run prosperity.royal_court\n")
                            proc.stdin.flush()
                        _, mapping = material_ids((root / TGREG).read_text(encoding="utf-8-sig"))
                        host.write(directory / "ready.json", {"runId": args.run, "port": port,
                                   "materials": mapping, "instance": str(item["_path"]), "artifacts": state["artifacts"]})
                        ready, until = True, time.monotonic() + args.timeout + 150
                    if line:
                        continue
                time.sleep(0.25)
            raise TimeoutError("Dedicated server deadline expired")
        finally:
            def stop():
                proc.stdin.write(b"stop\n")
                proc.stdin.flush()

            forced = host.terminate_verified(proc, stop, expected_identity=owner["child"])
            proc.stdin.close()
            state["cleanup"].update(serverForced=forced, serverExitCode=proc.poll())
            client_qa.delete_world(world, root, args.run)
            state["cleanup"]["worldDeleted"] = not world.exists()
            require(not forced and proc.poll() == 0, "Dedicated server shutdown was not clean")


def digests(artifacts):
    return {row["modId"]: row["sha256"] for row in artifacts}


def serve(args):
    directory = host.unredirected(SCRIPT.parent)
    require(sys.platform == "linux" and directory == host.ROOT.parent / "runs" / args.run,
            "Linux worker requires its exact remote run path")
    output = directory / "server"
    output.mkdir()
    state = {"runId": args.run, "status": "ERROR", "cleanup": {}}
    try:
        item = host.registered(host.REGISTRY, "gtsr")
        require(item["_path"] == host.ROOT / "Testlab/instances/GTSR/服务端", "Unexpected Linux instance")
        host.server_world(item)
        artifacts = host.bundle_artifacts(directory / "bundle.json", "gtsr")
        state["artifacts"] = digests(artifacts)
        children = {}
        with profiles(item, directory / "private", output, args.run, artifacts,
                      children, state["cleanup"], server=True) as (copies, owner, lock):
            server_process(args, directory, item, copies, owner, lock, children, state)
        state["status"] = "CLOSED"
    except Exception as exc:
        host.record_error(state, exc)
    finally:
        state["retained"] = (directory / "private").exists()
        archive = directory / "server.zip"
        with zipfile.ZipFile(archive, "x", zipfile.ZIP_DEFLATED) as bundle:
            for name, path in preparation.config_files(output).items():
                bundle.write(path, name)
        state["sha256"] = host.sha(archive)
        host.write(directory / "closed.json", state)
    return int(state["status"] != "CLOSED")


def check_report(value, run, name):
    require(value.get("runId") == run, f"{name}: report UUID mismatch")
    require(value.get("ok") is True, f"{name}: {value.get('error', 'invalid report')}", RuntimeError)
    require(value.get("actor") == name and value.get("step") == 255, f"{name}: wrong actor or unfinished run")


def check_tree_server(case):
    results = case.get("results", [])
    require(case.get("requested") == "prosperity.royal_court" and case.get("outcome") == "PASS"
            and len(results) == 1 and results[0].get("id") == case["requested"]
            and results[0].get("status") == "PASS" and results[0].get("details", {}).get("flankLanes") == 2,
            "Expected a cleared court with both flank lanes: " + str(case)[:1400])


def check_verdict(receipts):
    """Both real players and the dedicated server must agree throughout a full ten-cast fight."""
    server = receipts["server"]
    first, previous, serials = server["step-140"], None, set()
    for i in range(1, 11):
        step = f"step-{139 + i}"
        cast = server[step]
        require(cast["index"] == i and cast["phase"] == 4 and cast["skill"] == 11
                and all(cast[k] == first[k] for k in ("entity", "uuid", "round"))
                and cast["serial"] not in serials, f"{step}: duplicate or unrelated verdict")
        serials.add(cast["serial"])
        require(0 <= cast["start"] - cast["announced"] <= 1
                and cast["nextReady"] == cast["announced"] + 1200
                and cast["readyAt"] <= cast["announced"] <= cast["readyAt"] + (200 if i == 7 else 0),
                f"{step}: cooldown or priority violated")
        if previous is not None:
            require(cast["readyAt"] == server[f"step-{138 + i}"]["nextReady"], f"{step}: deadline moved")
        if i == 7:
            require(cast["foldStart"] < cast["readyAt"] < cast["foldEnd"] == cast["start"]
                    and cast["foldEnd"] - cast["foldStart"] == 141 and cast["foldAtReady"] > 0,
                    "Stasis must wait for the active fold and then take priority")
        previous = cast["start"]
        require(cast["stop"] - previous == 48 and cast["hit"] - previous == 108
                and cast["heldTicks"] == 60, f"{step}: stasis timing changed")
        before = [i - 1, i - 1 - int(i > 5)]
        after = [i % 10, i - int(i >= 5)]
        require(cast["marksBefore"] == before and cast["marksOnHit"] == after
                and cast["inside"] == [True, i != 5] and cast["pilotDead"] is (i == 10),
                f"{step}: individual life/absence handling failed")
        if i == 5:
            require(cast["marksOutside"] == cast["marksReturned"] == before
                    and cast["leftAt"] < cast["stop"] < cast["returnedAt"] < cast["hit"],
                    "Watch replacement lost a prior verdict or joined the wrong stasis")
        if i == 2:
            require(cast["disconnected"] and cast["rejoined"] and cast["rejoinedMarks"] == [1, 1]
                    and receipts["GtsrWatch"][step].get("rejoined"), "One-life reconnect did not restore the HUD")
        if i == 3:
            require(cast["untracked"] == 60 and cast["tracked"] == 72
                    and 60 <= receipts["GtsrWatch"][step].get("restoredAt", -1) < 108,
                    "Tracking restart failed to replay an active hold")
        for n, actor in enumerate(ACTORS):
            client = receipts[actor][step]
            require(client["index"] == i and client["respawns"] == int(n == 0 and i == 10)
                    and (i == 5 and n == 1 or client["marks"] == after[n]), f"{step}: HUD mismatch on {actor}")
    home, empty = server["step-150"], server["step-151"]
    require(server["step-149"]["deathSource"] == "gtsr.verdict" and home["newPlayer"] is True
            and home["marks"] == [0, 9] and home["round"] == first["round"], "Wrong life after respawn")
    require(empty["oneLeft"] == [0, 9] and empty["marks"] == [0, 0] and empty["phase"] == 1
            and empty["roundBefore"] == first["round"] and empty["roundAfter"] == first["round"] + 1
            and empty["fullHealth"] == 999000, "Last exit failed to reset the Court exactly once")
    for actor, count in zip(ACTORS, (0, 9)):
        require(receipts[actor]["step-150"]["marks"] == count and receipts[actor]["step-151"]["marks"] == 0,
                f"Wrong HUD marks on return or exit for {actor}")


def check_techniques(receipts):
    server = receipts["server"]
    for i, (key, code, slot, phase, impacts, _) in enumerate(TECHNIQUES):
        prep, shot = f"step-{cases.PREPARE + i}", f"step-{100 + i}"
        row = server[shot]
        require((row["key"], row["code"], row["skill"], row["phase"]) == (key, code, slot, phase),
                f"{key}: wrong live action")
        full = cases.FULL[key[0]]
        if i + 1 == len(TECHNIQUES) or TECHNIQUES[i+1][1] != code:
            require(0 < row["beforeExit"] == row["oneSurvivor"] < row["fullHealth"] == full
                    and row["roundAfter"] == row["roundBefore"] + 1
                    and row["resetAfter"] == 1 and row["emptyTicks"] >= 4,
                    f"{key}: battlefield did not reset exactly once after the last departure")
            if key == "C11-side":
                require(row["marksAfterReset"] == [0, 0], "C11: private marks left after team reset")
        ticks, first = row["tickMicros"], row["firstSampleAge"]
        require(first < 0 and len(ticks) == row["end"] - first + 1
                and all(type(us) is int and us >= 0 for us in ticks), f"{key}: incomplete server timing")
        require(row["entity"] > 0 and row["site"] and row["uuid"]
                and all(row[k] == server[prep][k] for k in ("key", "entity", "uuid", "site", "phase", "code")),
                f"{key}: body changed during rendezvous")
        if code.startswith("do-") and (i == 0 or TECHNIQUES[i-1][1] != code):
            require(server[prep].get("expandedPlaza") is True, f"{key}: missing expanded site verification")
        for hit in row["damage"]:
            require(hit["actor"] in ("pilot", "watch") and 0 < hit["after"] < hit["before"]
                    and math.isclose(hit["before"] - hit["after"], hit["amount"], abs_tol=.001)
                    and hit["tick"] == row["start"] + hit["age"], f"{key}: inconsistent life sample {hit}")
        cases.check_mechanics(key, row)
        cases.check_damage(key, row)
        stasis = key in ("C11", "C11-side")
        secondary = impacts if stasis else {"H2": ((72, 72, 20),), "K11": ((52, 52, 24),)}.get(key, ())
        for role, expected_hits in (("pilot", impacts), ("watch", secondary)):
            hits = [hit for hit in row["damage"] if hit["actor"] == role]
            for lo, hi, expected in expected_hits:
                taken = [h for h in hits if lo <= h["age"] <= hi]
                require(len(taken) == 1 and math.isclose(taken[0]["amount"], expected, abs_tol=.01),
                        f"{key}: expected {expected} HP at {lo}..{hi} on {role}, got {hits}")
            if impacts:
                require(len(hits) == len(expected_hits), f"{key}: unexpected repeat hit on {role}")
            if key == "K11":
                require(all(h["age"] != 126 for h in hits), "K11: gather dealt damage")
        if stasis:
            require((row.get("stop"), row.get("resume"), row.get("heldTicks")) == (48, 108, 60)
                    and row.get("pilotLock") != row.get("watchLock"), "C11: incomplete or duplicate lock")
            before = int(key == "C11-side")
            require(row.get("marksBefore") == [before] * 2 and row.get("marksOnHit") == [before + 1] * 2
                    and row.get("marksAtEnd") == [before + 1] * 2, "C11: both victims must receive exactly one mark")
            if before:
                previous = server[f"step-{99 + i}"]
                require(row.get("naturalSelection") is True and row["readyAt"] - previous["start"] == 1200
                        and 0 <= row["start"] - row["readyAt"] <= 1
                        and row["uuid"] == previous["uuid"] and row["serial"] != previous["serial"],
                        "C11: no new automatic cast at the first idle opportunity")
        if key == "M4":
            a, b = row["pilotMark"], row["pilotEnd"]
            require(math.hypot(a[0] - b[0], a[2] - b[2]) > 1, "M4: pilot never moved")
        for name, identity in ACTORS.items():
            seen = receipts[name][shot]
            self_view = name == "GtsrPilot" or key == "C11"
            require(seen.get("serial") == row["serial"], f"{key}: cast serial changed for {name}")
            events = cases.beats(key)
            first_hit = events[0]["t"]
            last_cast_hit = min(events[-1]["t"], 38) if key == "H10" else events[-1]["t"]
            require(receipts[name][prep]["recipient"] == identity and seen["respawns"] == 0
                    and seen["camera"] == ("self" if self_view else "other")
                    and 0 <= seen["firstCast"] < first_hit and seen["lastCast"] >= last_cast_hit,
                    f"{key}: wrong cast or perspective for {name}")
            role = "pilot" if name == "GtsrPilot" else "watch"
            if any(h["actor"] == role for h in row["damage"]):
                require(seen["minimumHp"] < seen["hp"], f"{key}: {name} did not observe its own injury")
            if stasis:
                require(seen.get("heldTicks", 0) > 0 and seen["stop"] < seen["resume"],
                        f"C11: missing local hold/release for {name}")


def check_pair(receipts, run, lane):
    """Compare independent observations after collection. RaidSync carries only the step number."""
    require(lane in PAIR_LANES, f"Unexpected pair lane {lane}")
    fields = {1: "", 255: ""}
    if lane in ("guns", "all"):
        for step in range(100, 117):
            fields[step] = "stage serial shots magazine reserve mode"
            if step in FIRE_STEPS:
                fields[step] += " target hpAfter"
            if step in (106, 107, 109):
                fields[step] += " refunded"
    if lane in ("boss", "all"):
        for step in range(10, 43):
            live = 11 <= step <= 17 or 21 <= step <= 27 or 31 <= step <= 35 or 37 <= step <= 40
            fields[step] = "entity kind hp max layers phase" if live else ""
        for step in range(50, 65):
            fields[step] = "stage entity kind layers departedEntity scene" if step % 5 == 4 else (
                "stage entity kind site uuid state phase max" + ("" if step % 5 == 1 else " hp layers"))

    if lane == "techniques":
        for i in range(len(TECHNIQUES)):
            fields[cases.PREPARE + i] = "key code entity site uuid phase"
            fields[100 + i] = fields[cases.PREPARE + i] + " skill"
    if lane == "verdict":
        fields[cases.PREPARE + cases.ORDER.index("C11")] = "key code entity site uuid phase"
        fields.update({step: "" for step in range(140, 152)})
    if lane in TREE_STEPS:
        for step in TREE_STEPS[lane]:
            fields[step] = "phase layers" if 82 <= step <= 85 else ""
    server = receipts["server"]
    expected = {f"step-{step}" for step in fields}
    for name in ("server", *ACTORS):
        receipt = receipts[name]
        check_report(receipt, run, name)
        diff = expected ^ {k for k in receipt if k.startswith("step-")}
        require(not diff, f"{name}: unexpected or missing {lane} steps {sorted(diff)}")
        first = receipt["step-1"]
        if name == "server":
            require(first.get("worldSeed") == RANGE_SEED, "Wrong regression seed for the range")
        else:
            require(first.get("trackedPeer") is True and first.get("rangeFloor") is True,
                    f"{name}: range or other actor was not loaded")
        ids = receipt["tgregworks.ids"]
        require(len(ids) == len(set(ids.values())) == 18, f"{name}: missing or duplicate alloy IDs")
        require(ids == server["tgregworks.ids"], f"{name}: alloy IDs differ from dedicated server")
        for step, keys in fields.items():
            key = f"step-{step}"
            row = receipt[key]
            if lane == "tree-focus" and step in (70, 81, 90):
                light = row.get("blockLight")
                require(type(light) is int and (9 if step == 90 else 0) <= light <= 15,
                        f"{name} {key}: invalid blockLight {light!r}")
                if name != "server":
                    require(row.get("nightVision") is (name == "GtsrWatch"), f"{name} {key}: wrong nightVision")
            for field in keys.split():
                value = server[key].get(field)
                require(value is not None and type(row.get(field)) is type(value) and row[field] == value,
                        f"{name} {key}: {field}={row.get(field)!r}, server={value!r}")
            if step in (51, 56, 61):
                # Revival advances between samples. Check each reading against its own tick.
                hp = 1 + (row["max"] - 1) * row["revivalTicks"] / (200 if step == 61 else 208)
                require(math.isclose(row["hp"], hp, rel_tol=2e-7) and row["layers"] == math.ceil(row["hp"] / 1000),
                        f"{name} {key}: inconsistent revival health or layers")
            if name != "server" and 10 <= step <= 42:
                role = "pilot" if name == "GtsrPilot" else "watch"
                require(row["world"] == server[key][role][0], f"{name} {key}: dimension mismatch")

    if lane in ("guns", "all"):
        # The box is never swapped. A mode transition must return the unspent rounds before reloading.
        total = 60
        for step, mode, capacity in ((104, 0, 12), (105, 0, 12), (106, 1, 12),
                                     (107, 2, 8), (108, 2, 8), (109, 0, 12)):
            row = server[f"step-{step}"]
            shots = row["shots"]
            minimum = {105: 1, 108: 2}.get(step, 0)
            require(type(shots) is int and (minimum <= shots < capacity if minimum else shots == 0),
                    f"step-{step}: unexpected QLZ04 shots")
            if step == 108:
                require(row["drumTicks"] == (shots - 1) * 4, "QLZ04 drum cadence")
            if step in (106, 107, 109):
                require(row["refunded"] == total, f"step-{step}: incorrect QLZ04 refund")
            total -= shots
            require((row["mode"], row["magazine"]) == (mode, capacity - shots)
                    and row["magazine"] + row["reserve"] == total, f"step-{step}: QLZ04 ammo imbalance")
    if lane in ("boss", "all"):
        pulse = server["step-32"]
        require(all(pulse.get(k) is True for k in ("nativeRays", "glassIntact", "scar"))
                and pulse["before"] == pulse["max"] == 500000 and pulse["after"] == pulse["hp"] == 450000,
                "step-32: IC2 protection or damage mismatch")
        for step, role in ((13, "pilot"), (23, "watch")):
            row = server[f"step-{step}"]
            x, y, z = row["spawn"]
            require(row["atRespawn"][:4] == [row[role][0], x + .5, y, z + .5], f"step-{step}: wrong respawn")
            require(server[f"step-{step + 1}"]["escapeDimension"] == 0, f"step-{step + 1}: no overworld escape")
        require(server["step-36"]["binding"] == server["step-37"]["binding"], "Retaliation changed binding")
    if lane == "tree":
        remaining = 32
        for room, guards in enumerate((3, 4, 5, 4, 3, 4, 5, 4)):
            row = server[f"step-{73+room}"]
            remaining -= guards
            require(0 <= row.get("entryRadius", -1) <= 10, f"Room {room + 1} cleared from outside")
            require(row["cleared"] is True and row.get("remaining") == remaining,
                    f"Room {room + 1} still sealed or wrong guard count")
        require(all(receipt["step-87"].get("room") == 8 for receipt in receipts.values()),
                "Root lamp did not return both actors to the last room")
        for name in ACTORS:
            elapsed = receipts[name]["step-87"].get("returnMs")
            require(type(elapsed) is int and 0 < elapsed < 240000, f"Missing return time for {name}")
        require(server["step-88"].get("disconnected") is True and
                all(receipts[name]["step-88"].get("rejoined") is True for name in ("server", "GtsrWatch")),
                "step-88: missing Watch reconnect")
        death = server["step-89"]
        at = death.get("atRespawn")
        require(death.get("died") == "GtsrPilot" and death.get("respawned") is True
                and isinstance(at, list) and len(at) == 5 and type(at[0]) is int and at[0] == 0
                and all(type(v) in (int, float) and math.isfinite(v) for v in at[1:]) and at[4] > 0,
                "step-89: missing Pilot death or invalid server respawn")
        for name, count in (("GtsrPilot", 1), ("GtsrWatch", 0)):
            observed = receipts[name]["step-89"].get("respawns")
            require(type(observed) is int and observed == count, f"{name} step-89: wrong respawn count")
    if lane in TREE_STEPS:
        require(server["step-70"]["layout"] == 4, "Wrong court layout")
        for n in range(82, 86):
            row = server[f"step-{n}"]
            require(row["phase"] == n - 81 and row["layers"] == (86 - n) * 60, "Wrong royal phase")
            require(all(v[f"step-{n}"].get("skill", 0) > 0 for v in receipts.values()), "No royal cast")
        aim = receipts["GtsrWatch"]["step-84"]
        skill, tick, focus = (aim.get(k) for k in ("aimSkill", "aimTick", "focusProgress"))
        # Use this camera's own cast. The third phase opens with Edict (impact 19), otherwise sample before 14.
        require(type(skill) is int and 1 <= skill <= 9 and skill == aim["skill"]
                and type(tick) is int and 0 < tick < (19 if skill == 9 else 14)
                and type(focus) in (int, float) and .9 <= focus <= 1 and aim.get("focusing") is True
                and aim.get("particleSetting") == 2 and aim.get("weapon") == "T20"
                and type(aim.get("shotSerial")) is int and aim["shotSerial"] == 0,
                "GtsrWatch step-84: missing pre-impact T20 aim at minimum particles")
        vault = server["step-86"]
        require(type(vault.get("crowns")) is int and vault["crowns"] == 1
                and vault.get("credited") == 2 and vault.get("gate") is True,
                "Wrong king credit, crown or vault gate")
        require(vault.get("unsealed") == 9 and receipts["GtsrWatch"]["step-86"].get("clicked") == 9
                and len(vault.get("stacks", [])) == 9 and all(n > 0 for n in vault["stacks"]),
                "Incomplete royal treasury")
        for name in ACTORS:
            returned = receipts[name]["step-90"]
            require(returned.get("sceneCleared") is True and returned.get("opened") == 9,
                    f"{name} step-90: stale court scene or vault")
        revisit = server["step-90"]
        require(revisit.get("emptyVault") == 9 and revisit.get("credited") == vault["credited"]
                and type(revisit.get("crowns")) is int and revisit["crowns"] == vault["crowns"],
                "step-90: vault contents, credit or crown count changed on return")
    if lane == "techniques":
        check_techniques(receipts)
    if lane == "verdict":
        check_verdict(receipts)
    return server["tgregworks.ids"]


@cache
def openal():
    """Only recording clients need GTMD's OpenAL helper. Keep the Linux worker independent."""
    require(WAVE_HELPER.is_file(), f"--record requires the GTMD capture helper at {WAVE_HELPER}")
    spec = importlib.util.spec_from_file_location("wave_output", WAVE_HELPER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def check_gun_audio(folder, frames, techniques=False):
    """Read the finalized OpenAL mix. Byte cursors can lag rendered frames by one output buffer."""
    wave = host.unredirected(folder / "game.wav")
    rate, align, start, size = openal().wave_data(wave)
    # OpenAL can honour the game's 44.1 kHz context over the device preference. Read source frames at native rate.
    rates = (44100, 48000) if techniques else (48000,)
    require(rate in rates and align == 4 and size and size % align == 0,
            f"{folder.name}: expected stereo PCM16 at {rates} Hz, received {rate} Hz")
    windows = {}
    with host.unredirected(folder / "film/audio.tsv").open(encoding="utf-8") as stream:
        require(stream.readline().rstrip("\n") == "file\twallMs\twaveBytes", "Unexpected audio.tsv header")
        previous = 0
        for frame, line in zip(frames, stream, strict=True):
            step, filename, timestamp = frame
            name, wall, cursor = line.rstrip("\n").split("\t")
            pos = int(cursor)
            require((name, int(wall)) == (filename, timestamp) and previous <= pos <= start + size,
                    f"{folder.name}: invalid sound clock at {filename}")
            previous = pos
            if techniques or step in FIRE_STEPS:
                require(pos > start and (pos - start) % align == 0, f"{folder.name}: no PCM cursor at {filename}")
                windows.setdefault(step, [pos, pos])[1] = pos
    shots = {}
    bps = rate * align
    with wave.open("rb") as stream:
        for step, (first, last) in windows.items():
            begin, end = max(start, first - bps // 4), min(start + size, last + bps // 4)
            stream.seek(begin)
            samples = array("h", stream.read(end - begin))
            if sys.byteorder != "little":
                samples.byteswap()
            shots[step] = {"fromMs": (first - start) * 1000 // bps, "toMs": (last - start) * 1000 // bps,
                           "peak": max(map(abs, samples))}
    # Dither alone can produce nonzero samples. A peak is not proof of a specific sound event.
    if techniques:
        require(len(shots) == len(TECHNIQUES) and all(row["peak"] > 32 for row in shots.values()),
                f"{folder.name}: missing or silent takes")
    else:
        require(any(row["peak"] > 32 for row in shots.values()), f"{folder.name}: silent firing windows")
    return {"rate": rate, "seconds": size / bps, "frames": len(frames), "shots": shots}


def index_techniques(folder, receipts, actor):
    """Join only successful framebuffer reads. Diagnostics also include unsaved render callbacks."""
    film = folder / "film"

    def rows(name):
        with host.unredirected(film / name).open(encoding="utf-8", newline="") as stream:
            yield from csv.DictReader(stream, delimiter="\t")

    heard = {}
    for row in rows("sounds.tsv"):
        if row["key"].startswith("gtsr:") and float(row["gain"]) > 0:
            heard.setdefault(int(row["step"]), {}).setdefault(row["key"][5:], []).append(int(row["ms"]))
    saved = (row for row in rows("diagnostics.tsv") if int(row["readNs"]) > 0)
    clips = {}
    with (film / "techniques-frames.tsv").open("w", encoding="utf-8", newline="") as stream:
        writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
        writer.writerow(("key", "step", "frame", "sequence", "ms", "tick", "cast", "skill", "file", "hp", "camera"))
        for sequence, (frame, diag) in enumerate(zip(rows("frames.tsv"), saved, strict=True), 1):
            step = int(frame["step"])
            server = receipts["server"][f"step-{step}"]
            camera = receipts[actor][f"step-{step}"]["camera"]
            skill = int(diag["skill"])
            require(all(diag[k] == frame[k] for k in ("step", "clip", "ms", "tick"))
                    and int(diag["boss"]) == server["entity"] and skill in (0, server["skill"])
                    and diag["camera"] == camera and int(diag["view"]) == int(camera == "other"),
                    f"{actor}: wrong frame, body or viewpoint {frame['file']}")
            clip = clips.setdefault(step, [])
            n = len(clip) + 1
            cast = int(diag["cast"]) if skill else -1
            clip.append(dict(frame=n, sequence=sequence, ms=int(frame["ms"]), tick=int(frame["tick"]),
                             cast=cast, file=frame["file"], hp=float(diag["hp"])))
            writer.writerow((server["key"], step, n, sequence, frame["ms"], frame["tick"], cast,
                             skill, frame["file"], diag["hp"], camera))

    result = {}
    for i, (key, _, _, _, _, cues) in enumerate(TECHNIQUES):
        step = 100 + i
        server = receipts["server"][f"step-{step}"]
        frames = clips[step]
        active = [p for p in frames if p["cast"] >= 0]
        require(active and frames[0]["cast"] == frames[-1]["cast"] == -1, f"{actor} {key}: clipped cast")
        sounds = heard.get(step, {})
        require(all(tag in sounds for tag in cues), f"{actor} {key}: missing {set(cues) - sounds.keys()}")
        if key == "M4":
            require(sounds[cues[0]][0] < sounds[cues[1]][0], f"{actor}: M4 cut sounded before the wound")
        ages = {h["age"] for h in server["damage"]} | {e["t"] for e in cases.beats(key)}
        if key in ("C11", "C11-side"):
            ages.update((48, 108))
        if key == "M4":
            ages.add(60)
        # F1 has a real burn pulse after the watched cast has returned to idle.
        end = active[-1]
        marks = {}
        for age in sorted(ages):
            if age <= end["cast"]:
                point = min(active, key=lambda p: abs(p["cast"] - age))
                marks[age] = dict(point, delta=point["cast"] - age)
            else:
                tick = end["tick"] + age - end["cast"]
                point = min(frames[end["frame"] - 1:], key=lambda p: abs(p["tick"] - tick))
                marks[age] = dict(point, delta=point["tick"] - tick)
        require(all(abs(point["delta"]) <= 6 for point in marks.values()),
                f"{actor} {key}: footage missing near server damage {marks}")
        result[key] = dict(camera=receipts[actor][f"step-{step}"]["camera"], frames=len(frames),
                           first=frames[0], last=frames[-1], opening=active[0], contacts=marks,
                           cues={tag: sounds[tag] for tag in cues})
    host.write(folder / "techniques.json", result)


def check_film(output, receipts, lane):
    """Check coverage after both writers have stopped. A frame per step doesn't establish continuity."""
    from PIL import Image

    guns = lane == "guns"
    techniques = lane == "techniques"
    steps = (set(range(100, 100 + len(TECHNIQUES))) if techniques else
             set(range(100, 117)) if guns else {step for step in TREE_STEPS[lane] if step <= 87})
    audio = {}
    for actor in ACTORS:
        status = receipts[actor].get("recording")
        require(status == "DRAINED", f"{actor}: recording not confirmed ({status})")
        index = host.unredirected(output / actor / "film/frames.tsv")
        missing = set(FIRE_STEPS) if guns else steps.copy()
        frames = []
        previous = (-1, -1)
        dimensions = None
        last_wall = step_start = 0
        with index.open(encoding="utf-8") as stream:
            require(stream.readline().rstrip("\n") == "clip\tstep\tms\ttick\tfile\tgain\twallMs",
                    f"{actor}: unexpected frames.tsv header")
            for line in stream:
                clip, step, ms, tick, name, gain, wall = line.rstrip("\n").split("\t")
                key = int(step), int(ms)
                now = int(wall)
                require(clip == step and key[0] in steps and 0 <= key[1] < 240000 and key > previous
                        and name == f"{key[0]}-{key[1]}.jpg" and int(tick) >= 0
                        and math.isfinite(float(gain)), f"{actor}: invalid frame {name}")
                require(now >= last_wall and (key[0] == previous[0] or now > step_start),
                        f"{actor}: reversed wall clock or ambiguous step start at {name}")
                if key[0] != previous[0]:
                    step_start = now
                last_wall = now
                jpg = index.parent / name
                require(not jpg.is_symlink() and jpg.is_file() and jpg.stat().st_size > 0,
                        f"{actor}: missing or empty frame {name}")
                try:
                    with Image.open(jpg, formats=["JPEG"]) as image:
                        if techniques and dimensions is None:
                            dimensions = image.size
                            require(dimensions in ((960, 540), (1280, 720), (1920, 1080)), f"Bad resolution {dimensions}")
                        require(image.size == (dimensions or (960, 540)), f"{actor}: unexpected frame dimensions {name}")
                        image.load()
                except OSError as exc:
                    raise ValueError(f"{actor}: unreadable frame {name}") from exc
                missing.discard(key[0])
                if guns or techniques:
                    frames.append((key[0], name, now))
                previous = key
        require(not missing, f"{actor}: no frames for steps {sorted(missing)}")
        if guns or techniques:
            audio[actor] = check_gun_audio(output / actor, frames, techniques)
        if techniques:
            audio[actor]["dimensions"] = dimensions
            index_techniques(output / actor, receipts, actor)
    return audio


def check_aim_frame(folder):
    from PIL import Image

    # The ordinary end-of-step screenshot is taken later. Reject a relabelled copy.
    def pixels(name):
        path = host.unredirected(folder / name)
        try:
            with Image.open(path, formats=["PNG"]) as image:
                require(image.width >= 960 and image.height >= 540, f"Wrong dimensions for {name}")
                rgb = image.convert("RGB")
                require(any(lo != hi for lo, hi in rgb.getextrema()), f"Blank {name}")
                return image.size, hashlib.sha256(rgb.tobytes()).digest()
        except OSError as exc:
            raise ValueError(f"Unreadable {name}") from exc

    size, aim = pixels("aim-84.png")
    reference, end = pixels("step-84.png")
    require(size == reference and aim != end, "Mismatched or duplicate aim-84.png")
    return host.sha(folder / "aim-84.png")


def check_results(args, output, state):
    receipts = {name: host.read(output / name / "report.json") for name in ("server", *ACTORS)}
    state["materialIds"] = check_pair(receipts, args.run, args.lane)
    if args.lane in TREE_STEPS:
        state["aimSha256"] = check_aim_frame(output / "GtsrWatch")
    if getattr(args, "record", False) and (args.lane in TREE_STEPS or args.lane in ("guns", "techniques")):
        state.update(business="PASS", recording="ERROR")
        audio = check_film(output, receipts, args.lane)
        if audio:
            state["audio"] = audio
        state["recording"] = "PASS"
    if args.lane == "techniques":
        if getattr(args, "watch_shader", None):
            pilot, watch = receipts["GtsrPilot"], receipts["GtsrWatch"]
            for i in range(len(TECHNIQUES)):
                step = f"step-{100+i}"
                require(pilot[step].get("shaderPack") is False and watch[step].get("shaderPack") is True,
                        f"{step}: the observer's shader pack must actually be active")
            views = {entry[0]:pilot[f"step-{100+i}"] for i,entry in enumerate(TECHNIQUES)}
            if "K11" in views:
                prison = views["K11"]
                require(154 <= prison["reload"] < prison["restored"] < 216, "Missing in-cast reload")
            if "C11" in views:
                still = views["C11"]
                require(55 <= still["menu"] < 75 and still["attackPresses"] >= 15, "Missing menu or attack probe")
                require(65 <= still["dropBlocked"] <= still["hotbarBlocked"] <= 95, "Missing same-tick keyboard probe")
        actors = {name: host.read(output / name / "techniques.json") for name in ACTORS} if getattr(args, "record", False) else {}
        joined = {}
        for i, (key, *_) in enumerate(TECHNIQUES):
            step = f"step-{100 + i}"
            server = receipts["server"][step]
            if getattr(args, "journey", False):
                cases.check_journey(key, server, [receipts[name][step] for name in ACTORS])
                for name in ACTORS:
                    for phase in range(1, 5):
                        shot = output / name / f"{server['code']}-phase{phase}.png"
                        require(shot.stat().st_size > 10000, f"{name}: empty phase capture {shot.name}")
            joined[key] = dict(server=server, clients={name: data[key] for name, data in actors.items()})
        host.write(output / "techniques.json", joined)
        state["techniques"] = "techniques.json"


def wait_ready(box, lock):
    until = time.monotonic() + STARTUP + 90
    while time.monotonic() < until:
        require(not stopped(lock, box.run_id), "Windows cancellation requested")
        if ready := box.read("ready.json"):
            return ready
        if closed := box.read("closed.json"):
            raise RuntimeError("Dedicated server failed to start: " + closed.get("error", "early shutdown"))
        if report := box.read("server/report.json"):
            check_report(report, box.run_id, "server")
        time.sleep(2)
    raise TimeoutError("No Linux Done marker")


def collect(box, cleanup):
    box.publish("stop.json", {})
    closed = box.wait("closed.json", 180, terminal=None)
    cleanup["linux"] = closed
    host.write(box.result / "closed.json", closed)
    path = box.download_verified("server.zip", closed["sha256"])
    server = box.result / "server"
    server.mkdir()
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            require((server / name).resolve().is_relative_to(server), "Unsafe evidence path")
            archive.extract(name, server)
    path.unlink()
    require(not closed["retained"], "Linux private profile retained for recovery")
    return closed


@contextmanager
def dedicated(args, output, lock, state):
    connection = PairRemote.from_workspace(WORKSPACE)
    connection.bind_run(args.run)
    directory = remote.make_run_dir(connection, args.run)
    box = remote.RemoteMailbox(connection, directory, output, args.run)
    unit = "codegt-testlab-gtsr-" + args.run
    submitted, closed = False, None
    state["linux"] = {"unit": unit, "directory": str(directory)}
    host.write(output / "linux-job.json", state["linux"])
    try:
        print("Staging exact Linux bundle", flush=True)
        remote.stage_bundle(connection, directory, args.bundle, "gtsr")
        if args.lane in ("techniques", "verdict"):
            check = connection.ssh([*remote.native_command(connection, "doctor", "gtsr", args.run),
                                    "--prepare", "--bundle", directory / "bundle.json"], check=False)
            plan = json.loads(check.stdout)
            host.write(output / "dedicated-doctor.json", plan)
            require(check.returncode == 0 and not plan.get("blockers"),
                    "Dedicated preflight failed: " + str(plan.get("blockers", []))[:600])
        worker = directory / SCRIPT.name
        connection.upload(SCRIPT, worker)
        require(connection.ssh(["sha256sum", "--", worker]).stdout.split()[0] == host.sha(SCRIPT),
                "Linux worker digest mismatch")
        submitted = True
        connection.start_job(unit, ["python3", "-B", worker, "--serve", "--run", args.run,
                                    "--lane", args.lane, "--timeout", str(args.timeout), *(["--takes", args.takes] if args.takes else []),
                                    *(["--journey"] if getattr(args, "journey", False) else []),
                                    *(["--sample-server"] if getattr(args, "sample_server", False) else [])],
                             runtime=STARTUP + args.timeout + 450)
        ready = wait_ready(box, lock)
        require(ready["instance"] == str(connection.code / "Testlab/instances/GTSR/服务端")
                and ready["artifacts"] == state["artifacts"], "Wrong Linux server instance or artifacts")
        print("Linux dedicated ready, syncing materials", flush=True)
        host.write(output / "ready.json", ready)
        if args.lane == "tree-server":
            yield box, None, None
        else:
            with connection.forward(ready["port"]) as port:
                yield box, port, ready["materials"]
    finally:
        try:
            if submitted:
                closed = collect(box, state["cleanup"])
        finally:
            # make_run_dir exclusively created this UUID. A lost SSH connection must preserve a possibly live run.
            if not submitted or closed:
                require(directory == connection.root / "runs" / remote.exact_id(args.run), "Unsafe Linux cleanup path")
                connection.ssh(["python3", "-B", "-c",
                                "import pathlib,shutil,sys; p=pathlib.Path(sys.argv[1]); "
                                "sys.exit('Retain unsafe path') if p.resolve()!=p or (p/'private').exists() "
                                "else shutil.rmtree(p)", directory])
                state["cleanup"]["linuxDirectoryDeleted"] = True
        if closed:
            require(closed["status"] == "CLOSED", closed.get("error", "Linux fixture cleanup failed"))


def client_spec(item):
    from client_prepare import validate_launch
    spec = validate_launch(host.read(client_qa.workspace("gtsr") / "client-launch.json"))
    cmd = spec["command"]
    require(Path(cmd[0]).resolve() == host.require_java26(item["client_java"]).resolve()
            and Path(spec["cwd"]).resolve() == item["_path"]
            and Path(cmd[cmd.index("--gameDir") + 1]).resolve() == item["_path"]
            and cmd[cmd.index("--accessToken") + 1] == "0"
            and cmd[cmd.index("--userProperties") + 1] == "{}"
            and cmd[cmd.index("--userType") + 1] == "legacy"
            and "--server" not in cmd and "--port" not in cmd,
            "Expected the registered offline GTSR Java 26 manifest")
    return spec


def client_command(args, spec, actor, profile, output, port):
    cmd = client_qa.command_with(spec, {"--gameDir": profile, "--username": actor, "--uuid": ACTORS[actor],
                                        "--width": 1280, "--height": 720})
    cmd = [arg for arg in cmd if not arg.startswith(("-Xms", "-Xmx", "-Dgtsr.uiqa.", "-Dmiaotest.host.",
                                                      "-Dgtsr.testlab.raid.", "-Duser.home=", "-Djava.io.tmpdir="))]
    cmd[1:1] = ["-Xms512M", "-Dfml.noGrab=true", *common_flags(args, output, profile),
                f"-Dgtsr.testlab.raid.actor={actor}", f"-Dgtsr.testlab.raid.port={port}",
                "-Dmiaotest.host.remoteLinux=true", f"-Dmiaotest.host.actorUuid={ACTORS[actor]}",
                f"-Dmiaotest.host.port={port}"]
    if getattr(args, "record", False):
        cmd.insert(1, "-Dgtsr.testlab.raid.record=true")
    if getattr(args, "watch_shader", None) and actor == "GtsrPilot":
        cmd.insert(1, "-Dgtsr.testlab.raid.recovery=true")
    return cmd


def start_client(stack, args, spec, actor, profile, output, port, children, cleanup, *, command_for=client_command):
    command = command_for(args, spec, actor, profile, output, port)
    desktop = f"MiaoHost-{actor}-{args.run}"
    env = dict(os.environ, APPDATA=str(profile / "AppData/Roaming"), LOCALAPPDATA=str(profile / "AppData/Local"),
               USERPROFILE=str(profile), TEMP=str(profile / "tmp"), TMP=str(profile / "tmp"), ALSOFT_DRIVERS="null")
    if getattr(args, "record", False):
        env.update(openal().wave_output(output))
    log = stack.enter_context((output / "stdout.log").open("wb"))
    api, handle, startup = host.create_private_desktop(desktop)
    record = cleanup[actor] = {}

    def close():
        record["desktopClosed"] = bool(api.CloseDesktop(handle))
        require(record["desktopClosed"], "Desktop close failed for " + actor)

    stack.callback(close)
    identity = None
    proc = children[actor] = host.launch_private_desktop(command, cwd=profile, startup=startup, stdout=log, env=env)

    def stop():
        record["forced"] = host.terminate_verified(proc, timeout=35, expected_identity=identity)
        record["exitCode"] = proc.poll()
        for path in (profile / "crash-reports").glob("*.txt"):
            shutil.copy2(host.unredirected(path), output / path.name)
        if (profile / TGREG).is_file():
            _, actual = material_ids((profile / TGREG).read_text(encoding="utf-8-sig"))
            host.write(output / "material-ids-at-exit.json", actual)

    stack.callback(stop)
    identity = host.identity(proc.pid)
    require(identity, "Client exited before identification: " + actor)
    host.write(output / "pid.json", {"runId": args.run, "identity": identity, "desktop": desktop, "port": port,
                                    "profile": str(profile), "actor": actor, "uuid": ACTORS[actor]})


def monitor(args, output, box, lock, children):
    pending = {"server", *ACTORS}
    until = time.monotonic() + args.timeout
    while time.monotonic() < until:
        require(not stopped(lock, args.run), "Windows cancellation requested")
        for name, process in children.items():
            path = output / name / "report.json"
            if name in pending and path.is_file():
                check_report(host.read(path), args.run, name)
                pending.remove(name)
                print(name, "reported success", flush=True)
            require(process.poll() is None, f"{name} exited before stop, see {path.parent / 'stdout.log'}")
        if "server" in pending and (value := box.read("server/report.json")) is not None:
            check_report(value, args.run, "server")
            pending.remove("server")
            print("Server reported success", flush=True)
        if not pending:
            return
        if closed := box.read("closed.json"):
            raise RuntimeError("Linux worker exited: " + closed.get("error", "premature shutdown"))
        time.sleep(2)
    raise TimeoutError("Missing receipts from " + ", ".join(sorted(pending)))


def client_memory(box=None, lock=None):
    until = time.monotonic() + STARTUP
    warned = False
    while host.available_memory() < host.required_memory(2) and time.monotonic() < until:
        if box is not None:
            require(not stopped(lock, box.run_id), "Windows cancellation requested")
            if report := box.read("server/report.json"):
                check_report(report, box.run_id, "server")
            if closed := box.read("closed.json"):
                raise RuntimeError("Dedicated server exited: " + closed.get("error", "premature shutdown"))
        if not warned:
            print("Waiting for physical memory for two clients", flush=True)
            warned = True
        time.sleep(5)
    return host.require_memory(2)


def watch_shader(profile, path):
    """Override only the disposable observer. No pack or settings are written to either original profile."""
    source = host.unredirected(path.absolute())
    require(source.is_file() and source.suffix.lower() == ".zip" and zipfile.is_zipfile(source)
            and re.fullmatch(r"[-a-zA-Z0-9. _+()]+", source.name), "Expected an unmodified shader pack ZIP")
    target = host.unredirected(profile / "shaderpacks" / source.name)
    target.parent.mkdir(exist_ok=True)
    shutil.copyfile(source, target)
    config = host.unredirected(profile / "config/shaders.properties")
    original = config.read_bytes().splitlines() if config.is_file() else []
    lines = [line for line in original if not re.match(rb"\s*(enableShaders|shaderPack)\s*[=:]", line)]
    lines.extend((b"enableShaders=true", b"shaderPack=" + source.name.encode("ascii")))
    config.write_bytes(b"\n".join(lines) + b"\n")
    return {"name": source.name, "sha256": host.sha(target)}


def clients(args, output, box, port, materials, spec, copies, children, lock, state, *, command_for=client_command):
    for name, profile in copies.items():
        align_materials(profile / TGREG, materials, output / name)
        if name == "GtsrWatch" and getattr(args, "watch_shader", None):
            state["watchShader"] = watch_shader(profile, args.watch_shader)
        journey = getattr(args, "journey", False)
        if journey and name == "GtsrWatch":
            # Both players fight on foot in the phase run. Widen the second view to 94 degrees.
            options = host.unredirected(profile / "options.txt")
            options.write_bytes(options.read_bytes().replace(b"fov:0.0", b"fov:0.6"))
        if journey or ((args.lane in TREE_STEPS or args.lane == "techniques") and getattr(args, "record", False)):
            hud = host.unredirected(profile / "config/InGameInfoXML.cfg")
            if hud.is_file():
                preparation.apply_config(hud, {"category": "general", "properties": {"ShowHUD": ("B", "false")}},
                                         hud.read_bytes())
    state["availableBytes"] = client_memory(box, lock)
    with ExitStack() as stack:
        try:
            for name, profile in copies.items():
                print("Starting private client", name, flush=True)
                start_client(stack, args, spec, name, profile, output / name, port, children, state["cleanup"],
                             command_for=command_for)
            monitor(args, output, box, lock, children)
        finally:
            for name in children:
                host.write(output / name / "stop.json", {"runId": args.run})
    for name in children:
        record = state["cleanup"][name]
        require(not record["forced"] and record["exitCode"] == 0, "Client shutdown was not clean: " + name)


def execute(args, item, spec, artifacts):
    output = host.unredirected(args.evidence.absolute() / args.run)
    private = WORKSPACE / ".artifacts/gtsr-pair" / args.run
    require(not output.is_relative_to(WORKSPACE / "Testlab") and not output.is_relative_to(private),
            "Evidence must stay outside registered instances and private profiles")
    output.mkdir(parents=True)
    state = {"runId": args.run, "status": "ERROR", "startedAt": host.stamp(), "cleanup": {},
             "artifacts": digests(artifacts), "lane": args.lane, "actors": ACTORS}
    print("Run evidence:", output, flush=True)
    children = {}
    try:
        if args.lane == "tree-server":
            state["actors"] = {}
            with dedicated(args, output, output / "server.lock", state) as (box, _, _):
                case = box.wait("server/court.json", args.timeout, terminal="closed.json")["business"]
                check_tree_server(case)
            require(state["cleanup"]["linux"]["status"] == "CLOSED", "Linux cleanup failed")
            state["status"] = "PASS"
            return 0
        client_memory()
        # Reserve headroom for crowds in the private WAV. Hodgepodge's logarithmic slider squares 0.5 to 0.25.
        with profiles(item, private, output, args.run, artifacts, children, state["cleanup"],
                      music=args.lane != "guns", master=0.5 if args.lane == "techniques" else 1.0) as (copies, _, lock):
            with dedicated(args, output, lock, state) as (box, port, materials):
                clients(args, output, box, port, materials, spec, copies, children, lock, state)
        check_results(args, output, state)
        state["status"] = "PASS"
    except Exception as exc:
        host.record_error(state, exc)
    finally:
        state["finishedAt"] = host.stamp()
        host.write(output / "report.json", state)
        print(json.dumps(state, ensure_ascii=False, indent=2))
    return 0 if state["status"] == "PASS" else 2


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle", type=Path)
    parser.add_argument("--evidence", type=Path)
    parser.add_argument("--run", type=uuid.UUID, default=uuid.uuid4())
    parser.add_argument("--lane", choices=(*PAIR_LANES, "tree-server"), default="all")
    parser.add_argument("--takes", default="", help="Comma-separated IDs from the book, C11-side or H12-clear stress shot (techniques only)")
    parser.add_argument("--timeout", type=int, default=1200, help="Client and fixture deadline in seconds")
    parser.add_argument("--record", action="store_true", help="Record bounded battle clips on both private clients")
    parser.add_argument("--sample-server", action="store_true", help="Sample only the dedicated tick thread on a separate diagnostic run")
    parser.add_argument("--journey", action="store_true",
                        help="After each empty-arena reset, play through all four phases on the same body")
    parser.add_argument("--watch-shader", type=Path, help="Test a local shader pack ZIP on the private observer only")
    parser.add_argument("--execute", action="store_true", help="Launch the registered TestLab pair")
    parser.add_argument("--serve", action="store_true", help=argparse.SUPPRESS)
    args = parser.parse_args(argv)
    args.run = str(args.run)
    if not 1 <= args.timeout <= 3600:
        parser.error("--timeout must be within 1..3600 seconds")
    if args.sample_server and (args.lane != "techniques" or args.record or args.watch_shader):
        parser.error("Server sampling requires a separate, unrecorded techniques run")
    if args.journey and (args.lane != "techniques" or args.record or args.watch_shader or args.sample_server
                         or not args.takes or len({k[:1] for k in args.takes.split(",")}) != len(args.takes.split(","))):
        parser.error("Use --journey on its own techniques run with one opening take per arena")
    if args.takes and (args.lane != "techniques" or not re.fullmatch(r"[FHKMC]\d{1,2}(?:-side|-clear)?(?:,[FHKMC]\d{1,2}(?:-side|-clear)?){0,63}", args.takes)):
        parser.error("Invalid technique IDs")
    if args.serve:
        return serve(args)
    if args.takes:
        global TECHNIQUES
        TECHNIQUES = cases.select(args.takes, SIGNATURES)
    if not args.bundle or not args.evidence:
        parser.error("--bundle and --evidence are required")
    if args.watch_shader and args.lane != "techniques":
        parser.error("--watch-shader requires the techniques lane")
    if args.record and args.lane == "verdict":
        parser.error("The ten-minute verdict lane saves only the key stills")
    if args.record and args.lane != "tree-server":
        openal()
    require(os.name == "nt", "Private Windows desktops required")
    item = host.registered(host.REGISTRY, "gtsr", "client")
    require(item["_path"] == WORKSPACE / "Testlab/instances/GTSR/客户端/.minecraft", "Unexpected client registration")
    spec = client_spec(item)
    args.bundle = args.bundle.resolve(strict=True)
    artifacts = host.bundle_artifacts(args.bundle, "gtsr")
    if args.execute:
        return execute(args, item, spec, artifacts)
    print(json.dumps({"status": "PREVIEW", "runId": args.run, "artifacts": digests(artifacts),
                      "availableBytes": host.available_memory(), "requiredBytes": host.required_memory(2)}))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
