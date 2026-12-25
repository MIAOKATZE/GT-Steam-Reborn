"""Capture a queue of boss casts on one private, lease-owned integrated client.

Use --boss dc-08 --shot tools/testlab/hive.json to include a T20 counter during the chorus.
Use --boss dc-02 --shot tools/testlab/foundry.json for the generated foundry.
Use --shot tools/testlab/royal-court.json to replay the court queue in one client.
Each --shot file contains a shot or an ordered list, e.g. {"skill":1,"phase":2,"x":-14,"z":3,"yaw":-102,"pitch":-14,
"warm":60,"before":20,"end":98,"inputs":[{"key":"jump","from":6,"until":11},
{"key":"right","from":26,"until":57,"distance":3.55}]}. Times are 20 Hz ticks relative to casting.
An optional "eye":[-16,4.5,11],"look":[-6,4,0] selects a detached camera on the same live player.
Player and camera offsets use the authored boss anchor. In the foundry, bossX offsets the
initial charge towards the east wall, and qlzAt fires a loaded QLZ at a chosen cast tick.
Without --execute only preflight runs. --export processes an existing recording and never launches Minecraft.
For dc-10 use tools/prosperity/verify_combat_audio.py --royal-mix <output> to check real playback.
"""
from __future__ import annotations

import argparse
import array
import bisect
import csv
import hashlib
import json
import os
from pathlib import Path
import statistics
import subprocess
import sys
import uuid
import wave

from prosperity_pair import host, openal, require


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def read_shots(paths, boss="dc-10"):
    shots = []
    for path in paths:
        value = read(path)
        shots.extend(value if isinstance(value, list) else [value])
    if boss == "walk":
        require(1 <= len(shots) <= 76 and all(isinstance(row,dict) for row in shots), "Expected 1-76 walks")
        for route in shots:
            require(type(route.get("number")) is int and 1 <= route["number"] <= 76
                    and isinstance(route.get("site"),str) and route["site"]
                    and isinstance(route.get("goals"),list) and 1 <= len(route["goals"]) <= 12
                    and all(isinstance(g,str) and g for g in route["goals"])
                    and type(route.get("capture",0)) is int and 0 <= route.get("capture",0) <= 160, "Invalid walk")
            if "gaze" in route:
                probe = route["gaze"]
                require(route is shots[-1] and route["number"] == 54 and isinstance(probe, dict)
                        and probe.get("skill") == 6 and probe.get("turn") is True, "Invalid archive follow-up")
        return shots
    require(1 <= len(shots) <= 32 and all(isinstance(row, dict) for row in shots), "Expected 1-32 shot objects")
    for shot in shots:
        weapon = shot.get("weapon")
        if weapon is not None:
            require(boss == "dc-10" and shot.get("skill") == 0
                    and weapon in ("lm12", "t20", "qlz04", "singularity", "containment"), "Invalid range stage")
            require(type(shot.get("third", False)) is bool and (shot.get("third") or not shot.get("eye"))
                    and type(shot.get("mode", 0)) is int and 0 <= shot.get("mode", 0) < (3 if weapon == "qlz04" else 2),
                    "Invalid weapon setup")
        for key, default, low, high in (("skill", None, 0 if weapon else 1, 10), ("end", None, 12, 360), ("phase", 2, 1, 4)):
            value = shot.get(key, default)
            require(type(value) is int and low <= value <= high, f"Invalid shot {key}")
        voice = shot.get("breakVoice", 0)
        require(type(voice) is int and (voice == 0 or
                boss == "dc-08" and shot["skill"] == 10 and 1 <= voice <= 5), "Invalid hive singer")
        start = shot.get("bossX", 0)
        shot_at = shot.get("qlzAt", -1)
        require(type(start) in (int, float) and (start == 0 or
                boss == "dc-02" and shot["skill"] == 2 and abs(start) <= 10), "Invalid charge origin")
        require(type(shot_at) is int and (shot_at == -1 or
                boss in ("dc-02", "do-01") and 0 <= shot_at < shot["end"] - 5), "Invalid QLZ shot")
        plaza = boss == "do-02"
        chase = shot.get("chase", False)
        require(type(chase) is bool and (not chase or boss == "do-01"), "Invalid tribunal pursuit")
        phase = shot.get("phase", 2)
        require(boss not in ("do-01", "do-02") or shot["skill"] <= 8, "Invalid archive skill")
        beam, blast = shot.get("fieldAt", -1), shot.get("reactorAt", -1)
        require(type(beam) is int and (beam == -1 or
                plaza and phase == 3 and 0 <= beam < shot["end"] - 5), "Invalid 1225 trigger")
        require(type(blast) is int and (blast == -1 or plaza and phase == 4
                and shot is shots[-1] and 0 <= blast <= shot["end"] - 240), "Invalid archive finish")
    return shots


def verify_helper():
    # An old, internally consistent helper can still reject scriptOnly before Minecraft opens a world.
    source = Path(__file__).resolve().with_name("client_qa") / "Mui2ClientQa.java"
    receipt = source.parents[3] / "build/mui2-client-qa/qa-compile-receipt.json"
    require(receipt.is_file() and read(receipt).get("sourceSHA256") == hashlib.sha256(source.read_bytes()).hexdigest(),
            "Stale or missing client helper. Run python -B -X utf8 tools/testlab/client_qa/compile.py first")


def capture(args):
    shots = read_shots(args.shot, args.boss)
    if args.execute:
        verify_helper()
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    run = str(uuid.uuid4())
    plan = root / "plan.json"
    health = args.health_boost or {"dc-10": 11, "dc-02": 32}.get(args.boss, 64)
    host.write(plan, dict(scriptOnly="gtsr-royal-film-v1", runId=run, boss=args.boss, healthBoost=health,
                          shots=shots, review=args.review))
    env = dict(os.environ, **openal().wave_output(root), PYTHONDONTWRITEBYTECODE="1")
    options = ["--mod", "gtsr", "--lane", "client", "--case", "ui", "--client-plan", str(plan), "--prepare",
               "--bundle", str(args.bundle.resolve(strict=True)), "--evidence", str(root / "evidence"),
               "--run-id", run, "--timeout", "1800"]
    command = [sys.executable, "-B", "-X", "utf8", str(Path(host.__file__).resolve())]
    print("Owned integrated film", run, root, flush=True)
    for action in (["doctor", "run"] if args.execute else ["doctor"]):
        with (root / (action + ".log")).open("xb") as log:
            result = subprocess.run(command + [action] + options + (["--execute"] if action == "run" else []),
                                    env=env, stdout=log, stderr=subprocess.STDOUT, check=action=="doctor")
    if args.execute:
        report = read(root / "evidence" / run / "report.json")
        require(report["cleanup"]["jarsRestored"]
                and report["cleanup"]["configRestored"], "Incomplete host restoration")
        export(root, args.ffmpeg)
        result.check_returncode()
        require(report["status"] == "PASS", "Host reported a failure")


def rows(folder, stem):
    with (folder / (stem + ".tsv")).open(encoding="utf8", newline="") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def encode(folder, ffmpeg, frames, count, fps, width, height):
    command = [str(ffmpeg), "-v", "error", "-n", "-f", "rawvideo", "-pixel_format", "bgra",
               "-video_size", f"{width}x{height}", "-framerate", str(fps), "-i", "-", "-i", str(folder / "shot.wav"),
               "-vf", "vflip,scale=in_range=full:out_range=tv:out_color_matrix=bt709,format=yuv420p",
               "-color_primaries", "bt709", "-colorspace", "bt709", "-color_trc", "bt709", "-c:v", "libx264",
               "-threads", "4", "-crf", "16", "-preset", "fast", "-c:a", "aac", "-b:a", "224k",
               "-movflags", "+faststart", str(folder / "shot.mp4")]
    size = width * height * 4
    with (folder / "frames.bgra").open("rb") as stream, subprocess.Popen(command, stdin=subprocess.PIPE) as proc:
        for index in range(count):
            target = frames[0] + 1000 * index / fps
            nearest = bisect.bisect_left(frames, target)
            if nearest and target - frames[nearest - 1] <= frames[nearest] - target:
                nearest -= 1
            stream.seek(nearest * size)
            proc.stdin.write(stream.read(size))
    require(proc.returncode == 0, "FFmpeg failed on " + folder.name)


def export(root, ffmpeg):
    source = root / "game.wav"
    rate, align, start, length = openal().wave_data(source)
    require(align == 4 and rate in (44100, 48000), "Expected native stereo PCM")
    folders = sorted(root.glob("take-??-s??"))
    failed = []
    for folder in folders:
        try:
            if (folder / "failure.txt").exists():
                failed.append(folder.name)
                continue
            shot = read(folder / "shot.json")
            if "site" in shot:
                trace = rows(folder, "server")
                require(trace and trace[-1]["goal"] == "arrived" and len(trace) == shot["end"] + 1,
                        "Incomplete walk")
                if not shot.get("capture"):
                    print(folder.name, shot["site"], len(trace), "ticks, trace only", flush=True)
                    continue
            export_take(source, folder, ffmpeg, rate, align, start, length)
        except (ValueError, RuntimeError, OSError, KeyError, subprocess.SubprocessError) as problem:
            failed.append(folder.name)
            print(folder.name, problem, file=sys.stderr)
    require(len(folders) >= len(read(root / "plan.json")["shots"]), "Missing take")
    require(not failed, "Failed shots: " + ", ".join(failed))


def export_take(source, folder, ffmpeg, rate, align, start, length):
    fps = 30
    shot = read(folder / "shot.json")
    server = rows(folder, "server")
    frames = rows(folder, "frames")
    times = [int(row["wallMs"]) for row in frames]
    cursors = [int(row["waveBytes"]) - start for row in frames]
    width, height = map(int, (folder / "viewport.txt").read_text().split())
    require(len(times) > 1 and times == sorted(times) and cursors == sorted(cursors)
            and 0 < cursors[0] < cursors[-1] <= length and all(int(f["frame"]) == i for i, f in enumerate(frames))
            and (folder / "frames.bgra").stat().st_size == len(times) * width * height * 4,
            "Invalid recording clocks or frame count in " + folder.name)
    require([int(row["cast"]) for row in server] == list(range(-shot["before"], shot["end"] + 1)),
            "Incomplete server trace")
    origins = [ms - n * 1000 / rate / align for ms, n in zip(times, cursors)]
    require(max(origins) - min(origins) < 175, "OpenAL cursor drift in " + folder.name)
    offset = round((times[0] - statistics.median(origins)) * rate / 1000) * align
    duration = times[-1] - times[0]
    count = duration * fps // 1000
    size = count * rate // fps * align
    require(0 <= offset <= length - size and size > 0, "Truncated original mix")
    with source.open("rb") as stream:
        stream.seek(start + offset)
        pcm = stream.read(size)
    peak = max(map(abs, array.array("h", pcm)))
    require(peak > 32, "Silent original mix in " + folder.name)
    with wave.open(str(folder / "shot.wav"), "wb") as out:
        out.setparams((2, 2, rate, 0, "NONE", "PCM"))
        out.writeframes(pcm)
    hits = [b for a, b in zip(server, server[1:]) if float(a["hp"]) > float(b["hp"])]
    summary = dict(frames=len(times), durationMs=duration,
                   captureFPS=round(1000 * (len(times) - 1) / duration, 2),
                   maxFrameGapMs=max(b-a for a, b in zip(times, times[1:])),
                   maxServerGapMs=max(int(b["wallMs"])-int(a["wallMs"]) for a, b in zip(server, server[1:])),
                   pcmRate=rate, pcmPeak=peak, pcmStart=start + offset, pcmBytes=size,
                   waveClockSpreadMs=round(max(origins) - min(origins), 2), hits=hits, sounds=rows(folder, "sounds"))
    if "site" in shot:
        summary.update(site=shot["site"], goals=shot["goals"])
    else:
        summary.update(skill=shot["skill"], phase=shot["phase"])
    if "lifted" in frames[0]:
        summary["blockMotion"] = {
            "maxSurfaces": max(int(f["surfaces"]) for f in frames),
            "maxTiles": max(int(f["tiles"]) for f in frames),
            "maxLifted": max(int(f["lifted"]) for f in frames),
            "maxLift": max(float(f["maxLift"]) for f in frames),
            "liftedFrames": sum(int(f["lifted"]) > 0 for f in frames),
        }
        if "blockVertices" in frames[0]:
            submitted = [int(f["blockVertices"]) for f in frames]
            summary["blockMotion"].update(maxBlockVertices=max(submitted), drawnFrames=sum(v > 0 for v in submitted))
    host.write(folder / "summary.json", summary)
    if ffmpeg:
        encode(folder, ffmpeg, times, count, fps, width, height)
    print(folder.name, "frames", len(times), "damage ticks", [row["cast"] for row in hits], flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--bundle", type=Path)
    parser.add_argument("--health-boost", type=int, choices=range(1, 201), metavar="LEVEL",
                        help="Health Boost level for this private survival actor (1..200)")
    parser.add_argument("--boss", choices=("dc-02", "dc-08", "dc-10", "do-02", "do-01", "walk"), default="dc-10")
    parser.add_argument("--shot", action="append", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--ffmpeg", type=Path)
    parser.add_argument("--review", type=int, default=0)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--execute", action="store_true")
    mode.add_argument("--export", action="store_true")
    args = parser.parse_args()
    if args.export:
        export(args.output.resolve(strict=True), args.ffmpeg)
    elif not args.bundle or not args.shot or not 0 <= args.review <= 180:
        parser.error("Choose --export or give --bundle, at least one --shot and 0-180 review seconds")
    else:
        capture(args)
