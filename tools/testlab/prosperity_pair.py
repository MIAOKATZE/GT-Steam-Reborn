"""Two offline, private Windows Forge clients against the registered GTSR Linux TestLab.

python -B -X utf8 tools/testlab/prosperity_pair.py --bundle bundle.json --evidence build/raid --execute
Without --execute, validate the local launch inputs only. Evidence goes in <evidence>/<run UUID>.
"""
from __future__ import annotations

import argparse
from contextlib import ExitStack, contextmanager
import hashlib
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
# Reproduces late GT ore generation at the 37-block radiation target on an ordinary stone floor.
RANGE_SEED = "-2335762560064843289"


def material_ids(data):
    """Return the line span and integers of the exact Forge materials.material-id section."""
    stack, span, ids = [], None, {}
    for index, raw in enumerate(data.splitlines()):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line == "}":
            require(stack, "Unexpected closing brace in TGregworks")
            if stack == ["materials", "material-id"]:
                require(span is None and ids, "Duplicate or empty TGregworks material-id category")
                span = (start, index)
            stack.pop()
        elif stack == ["materials", "material-id"]:
            match = re.fullmatch(r'I:(?:"([^"]+)"|([\w.-]+))\s*=\s*(\d+)', line)
            require(match, "Non-integer material-id entry in TGregworks: " + line)
            key = match[1] or match[2]
            require(key not in ids, "Duplicate material name: " + key)
            ids[key] = int(match[3])
        elif line.endswith("{"):
            stack.append(line[:-1].strip().strip('"'))
            start = index + 1
    require(not stack and span, "Missing or incomplete materials.material-id in TGregworks")
    return span, ids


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


def stage(source, profile, artifacts, replaced, server):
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
        # 1.7.10 stores (degrees - 70) / 40 in options.txt.
        (profile / "options.txt").write_text(
            "fullscreen:false\npauseOnLostFocus:false\nguiScale:2\nlang:zh_CN\nrenderDistance:5\n"
            "fov:0.0\nmaxFps:30\nenableVsync:false\nsoundCategory_master:1.0\nsoundCategory_music:1.0\n",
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
def profiles(item, private, output, run, artifacts, children, cleanup, *, server=False):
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
                stage(source, folder, artifacts, replaced, server)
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
            f"-Dgtsr.testlab.raid.run={args.run}", f"-Dgtsr.testlab.raid.receipts={output}",
            f"-Dgtsr.testlab.raid.lane={args.lane}", "-Dmiaotest.host.enabled=true",
            "-Dmiaotest.host.module=gtsr", "-Dmiaotest.host.profile=prosperity.raid",
            f"-Dmiaotest.host.runId={args.run}", f"-Dmiaotest.host.receiptDir={output}",
            f"-Dmiaotest.host.timeoutMillis={args.timeout * 1000}"]


def server_settings(source, root, world):
    props = host.properties(source / "server.properties")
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
    world = client_qa.create_world(root, args.run)
    port = server_settings(item["_path"], root, world)
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
    command = [str(host.require_java26(item["server_java"])), "-Xms1G", *common_flags(args, output, root),
               "-Djava.awt.headless=true", "-Duser.language=en", "-Dmiaotest.host.environment=true",
               f"-Dmiaotest.host.worldPath={world}", f"-Dgtsr.testlab.raid.world={world}",
               "@java9args.txt", "-jar", "lwjgl3ify-forgePatches.jar", "nogui"]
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
                if not ready:
                    line = reader.readline()
                    if b"/fml confirm" in line:
                        raise RuntimeError("Dedicated server waiting for /fml confirm")
                    if b"Done (" in line:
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


def check_pair(receipts, run, lane):
    """Compare independent observations after collection. RaidSync carries only the step number."""
    fields = {1: "", 255: ""}
    if lane != "boss":
        for step in range(100, 117):
            fields[step] = "stage serial shots magazine reserve mode"
            if step in (101, 103, 105, 108, 111, 113, 115):
                fields[step] += " target hpAfter"
            if step in (106, 107, 109):
                fields[step] += " refunded"
    if lane != "guns":
        for step in range(10, 43):
            live = 11 <= step <= 17 or 21 <= step <= 27 or 31 <= step <= 35 or 37 <= step <= 40
            fields[step] = "entity kind hp max layers phase" if live else ""
        for step in range(50, 65):
            fields[step] = "stage entity kind layers departedEntity scene" if step % 5 == 4 else (
                "stage entity kind site uuid state phase max" + ("" if step % 5 == 1 else " hp layers"))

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

    if lane != "boss":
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
    if lane != "guns":
        pulse = server["step-32"]
        require(all(pulse.get(k) is True for k in ("nativeRays", "glassIntact", "scar"))
                and pulse["before"] - pulse["after"] == 99900, "step-32: IC2 protection or damage mismatch")
        for step, role in ((13, "pilot"), (23, "watch")):
            row = server[f"step-{step}"]
            x, y, z = row["spawn"]
            require(row["atRespawn"][:4] == [row[role][0], x + .5, y, z + .5], f"step-{step}: wrong respawn")
            require(server[f"step-{step + 1}"]["escapeDimension"] == 0, f"step-{step + 1}: no overworld escape")
        require(server["step-36"]["binding"] == server["step-37"]["binding"], "Retaliation changed binding")
    return server["tgregworks.ids"]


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
    connection = remote.Remote.from_workspace(WORKSPACE)
    directory = remote.make_run_dir(connection, args.run)
    box = remote.RemoteMailbox(connection, directory, output, args.run)
    unit = "codegt-testlab-gtsr-" + args.run
    submitted, closed = False, None
    state["linux"] = {"unit": unit, "directory": str(directory)}
    host.write(output / "linux-job.json", state["linux"])
    try:
        print("Staging exact Linux bundle", flush=True)
        remote.stage_bundle(connection, directory, args.bundle, "gtsr")
        worker = directory / SCRIPT.name
        connection.upload(SCRIPT, worker)
        require(connection.ssh(["sha256sum", "--", worker]).stdout.split()[0] == host.sha(SCRIPT),
                "Linux worker digest mismatch")
        submitted = True
        connection.start_job(unit, ["python3", "-B", worker, "--serve", "--run", args.run,
                                    "--lane", args.lane, "--timeout", str(args.timeout)],
                             runtime=STARTUP + args.timeout + 450)
        ready = wait_ready(box, lock)
        require(ready["instance"] == str(connection.code / "Testlab/instances/GTSR/服务端")
                and ready["artifacts"] == state["artifacts"], "Wrong Linux server instance or artifacts")
        print("Linux dedicated ready, syncing materials", flush=True)
        host.write(output / "ready.json", ready)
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
    if getattr(args, "record", False) and args.lane != "guns":
        cmd.insert(1, "-Dgtsr.testlab.raid.record=true")
    return cmd


def start_client(stack, args, spec, actor, profile, output, port, children, cleanup):
    command = client_command(args, spec, actor, profile, output, port)
    desktop = f"MiaoHost-{actor}-{args.run}"
    env = dict(os.environ, APPDATA=str(profile / "AppData/Roaming"), LOCALAPPDATA=str(profile / "AppData/Local"),
               USERPROFILE=str(profile), TEMP=str(profile / "tmp"), TMP=str(profile / "tmp"), ALSOFT_DRIVERS="null")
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


def clients(args, output, box, port, materials, spec, copies, children, lock, state):
    for name, profile in copies.items():
        align_materials(profile / TGREG, materials, output / name)
    state["availableBytes"] = client_memory(box, lock)
    with ExitStack() as stack:
        try:
            for name, profile in copies.items():
                print("Starting private client", name, flush=True)
                start_client(stack, args, spec, name, profile, output / name, port, children, state["cleanup"])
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
        client_memory()
        with profiles(item, private, output, args.run, artifacts, children, state["cleanup"]) as (copies, _, lock):
            with dedicated(args, output, lock, state) as (box, port, materials):
                clients(args, output, box, port, materials, spec, copies, children, lock, state)
        receipts = {name: host.read(output / name / "report.json") for name in ("server", *ACTORS)}
        state["materialIds"] = check_pair(receipts, args.run, args.lane)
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
    parser.add_argument("--lane", choices=("all", "guns", "boss"), default="all")
    parser.add_argument("--timeout", type=int, default=1200, help="Client and fixture deadline in seconds")
    parser.add_argument("--record", action="store_true", help="Record bounded battle clips on both private clients")
    parser.add_argument("--execute", action="store_true", help="Launch the registered TestLab pair")
    parser.add_argument("--serve", action="store_true", help=argparse.SUPPRESS)
    args = parser.parse_args(argv)
    args.run = str(args.run)
    if not 1 <= args.timeout <= 3600:
        parser.error("--timeout must be within 1..3600 seconds")
    if args.serve:
        return serve(args)
    if not args.bundle or not args.evidence:
        parser.error("--bundle and --evidence are required")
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
