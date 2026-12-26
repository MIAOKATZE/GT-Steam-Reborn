# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
"""Inspect RoyalFilm's sparse passage windows without changing the game, clocks or original mix."""
from __future__ import annotations

import array
import collections
import json
import re
import statistics
import wave


def clip(root, frames, rate, align, start, length, size, ffmpeg, encode):
    name = frames[0]["clip"]
    if not re.fullmatch(r"\d{3}-(?:dc|do)-\d\d-[a-z0-9-]+", name):
        raise ValueError("Invalid window name")
    folder = root / name
    width, height = size
    times = [int(r["wallMs"]) for r in frames]
    pcm = [int(r["waveBytes"]) - start for r in frames]
    if (len(times) < 2 or times != sorted(times) or pcm != sorted(pcm) or pcm[0] < 0 or pcm[-1] > length
            or [int(r["index"]) for r in frames] != list(range(len(times)))
            or (folder / "frames.bgra").stat().st_size != len(times) * width * height * 4):
        raise ValueError("Incomplete frames or clock")
    origins = [t - n * 1000 / rate / align for t, n in zip(times, pcm)]
    offset = round((times[0] - statistics.median(origins)) * rate / 1000) * align
    fps = 15
    count = (times[-1] - times[0]) * fps // 1000
    n = count * rate // fps * align
    if n == 0 or offset < 0 or offset + n > length or max(origins) - min(origins) >= 175:
        raise ValueError("No reliable interval in original OpenAL mix")
    with (root / "game.wav").open("rb") as stream:
        stream.seek(start + offset)
        data = stream.read(n)
    with wave.open(str(folder / "shot.wav"), "wb") as dest:
        dest.setparams((2, 2, rate, 0, "NONE", "PCM"))
        dest.writeframes(data)
    if ffmpeg and not (folder / "shot.mp4").exists():
        encode(folder, ffmpeg, times, count, fps, width, height)
    return dict(start=times[0], end=times[-1], frames=len(times), pcmStart=start + offset, pcmBytes=n,
                peak=max(map(abs, array.array("h", data))), spreadMs=round(max(origins) - min(origins), 2))


def verdict(native, result, check):
    """A single uninterrupted natural cooldown followed by nine shortened waits, never synthetic hits."""
    events = collections.defaultdict(list)
    for row in native:
        events[row["event"]].append(row)

    def ticks(name):
        return [int(row["tick"]) for row in events[name]]

    counts = {int(row["sentences"]) for row in native}
    starts = ticks("stasis-cast")
    result.update(beforeVerdict=max(counts), stasisCasts=len(starts))
    check(counts == set(range(10)), "Missing a judgment or its automatic reset")
    check(len(starts) == 10 and len(ticks("ready-4")) == 1, "Expected ten native stasis casts")
    if len(starts) != 10 or len(ticks("ready-4")) != 1:
        return
    first = starts[0]
    ready = ticks("ready-4")[0] + 1
    due = ticks("stasis-due")
    result.update(firstCooldownTicks=due[0] - ready if len(due) == 1 else None,
                  waitForFreeCast=first - due[0] if len(due) == 1 else None,
                  acceleratedWaits=len(ticks("stasis-ready")))
    check(due == [ready + 1200] and 0 <= first - due[0] < 141, "Initial stasis cooldown")
    check(starts == [first + 168 * i for i in range(10)], "Stasis recovery was truncated or delayed")
    check(ticks("stasis-lock") == [t + 48 for t in starts], "Stasis lock targets")
    check(ticks("stasis-ready") == [t + 108 for t in starts[:-1]], "Premature or missing accelerated wait")
    final = starts[-1] + 108
    check(ticks("gtsr.verdict") == ticks("verdict") == [final]
          and events["verdict"][0]["sentences"] == "0", "Tenth judgment was not lethal or did not reset")
    trace = [r for r in events["-"] if first <= int(r["tick"]) < final]
    check([int(r["tick"]) for r in trace] == list(range(first, final)), "Incomplete stasis trace")
    check(all(r["skill"] == "11" and int(r["cast"]) == elapsed % 168
              and int(r["sentences"]) == (elapsed + 60) // 168
              for elapsed, r in enumerate(trace)), "Unexpected attack, clock or mark during stasis")
    check(all(len(events[key]) == 1 for key in ("new-player", "respawn", "resumed"))
          and all(row["phase"] == "1" and row["sentences"] == "0" and float(row["hp"]) == float(row["max"])
                  for key in ("respawn", "resumed") for row in events[key]),
          "Solo wipe did not restore phase one and clear personal marks")
    check(all(len(events[f"retry-cast-{phase}"]) == 1 for phase in range(1, 5)),
          "Missing a phase after the solo wipe")


def inspect(code, native, client, result, sentences, windows):
    events = {r["event"]: r for r in native if r["event"] != "-"}
    issues = result["issues"] = []

    def check(ok, reason):
        if not ok:
            issues.append(reason)

    def snap(label):
        return next((v for name, v in windows.items() if name[4:] == code + "-" + label), None)

    first, kill = events["awake"], events["kill"]
    maximum = int(float(first["max"]))
    result.update(owner=first["owner"], body=first["body"], hp=maximum, phases=[])
    check(first["body"] == kill["body"] and float(kill["hp"]) == 0, "Non-native kill")
    check(maximum == {"dc-02": 160000, "dc-08": 100000, "dc-10": 240000,
                      "do-02": 500000, "do-01": 999000}[code], "Maximum health")
    active = [r for r in client if r["scene"] == code and r["entity"] == first["body"] and r["state"] == "2"]
    check(any(r["grounded"] == "true" and r["flying"] == r["allowFly"] == "false" for r in active),
          "No native flight lock")
    for phase in range(1, 5):
        casting = events[f"cast-{phase}"]
        end = events[f"shift-{phase}"] if phase < 4 else kill
        hp = maximum * (5 - phase) // 4
        layers = (hp + 999) // 1000
        same = [r for r in active if int(r["layers"]) == layers and int(r["wallMs"]) <= int(end["wallMs"])]
        check(int(casting["phase"]) == phase and int(casting["skill"]) > 0 and casting["body"] == first["body"]
              and float(casting["hp"]) == hp and casting["lock"] == "0", f"Phase {phase} native cast")
        # The overlay reads the tracked body each frame and only falls back to the slower site stream
        # outside tracking range. Never substitute a server-side cast for either client observation.
        visible = [r for r in same if int(r["wallMs"]) >= int(casting["wallMs"])]
        hud = [r for r in visible if r.get("hudSkill", r["skill"]) == casting["skill"]]
        wire = [r for r in visible if r["skill"] == casting["skill"]]
        check(hud, f"Phase {phase} HUD or skill")
        check(wire, f"Phase {phase} site snapshot")
        check(snap(f"cast-{phase}") and snap(f"shift-{phase}" if phase < 4 else "kill"),
              f"Missing phase {phase} film")
        summary = dict(phase=phase, hp=hp, layers=layers, skill=int(casting["skill"]), hudSamples=len(same),
                       titleSamples=len(hud), trackedSamples=sum(r.get("tracked") == "true" for r in hud),
                       snapshotSamples=len(wire))
        result["phases"].append(summary)
        if phase == 4:
            break
        until = events[f"ready-{phase + 1}"]
        probes = [r for r in native if r["event"] == f"immune-{phase}"]
        duration = int(until["tick"]) - int(end["tick"])
        remain = maximum * (4 - phase) // 4
        summary.update(remaining=remain, lockTicks=duration, probes=[int(r["lock"]) for r in probes])
        check(duration == 60 and float(end["hp"]) == remain and end["lock"] == "60" and until["lock"] == "0"
              and int(until["phase"]) == phase + 1 and int(until["tick"]) < int(events[f"cast-{phase + 1}"]["tick"]),
              f"Phase {phase} lock clock or health floor")
        check(len(probes) == 2 and all(0 < int(r["lock"]) <= 30 and float(r["hp"]) == remain for r in probes),
              f"Missing phase {phase} immune strike")
        check(any(int(r["lock"]) > 0 and float(r["hp"]) == remain for r in active), f"Phase {phase} client lock")
    check(any(name[4:].startswith(code + "-") and v["peak"] > 32 for name, v in windows.items()),
          "No active PCM in any scene window")
    if code == "dc-10":
        if "sentry" in events or "sentry-failed" in events:
            check(snap("sentry") and "sentry-strike" in events and "sentry-failed" not in events,
                  "Missing room guard response or recording")
        result["guards"] = sum(r["event"] == "guard" for r in native)
        check(result["guards"] > 0 and any(int(r["guard"]) > 0 for r in active), "Missing phase II shield")
    if code != "do-02":
        check("settled" in events and "exit" in events and events["exit"]["inside"] == "false", "No arena exit")
        check(any(r["step"] == "OUTSIDE" and r["grounded"] == "false" and r["state"] == "-1" for r in client),
              "Stale flight or HUD restriction")
    if code == "do-02":
        check(kill["archiveOutcome"] == "retaliation", "Premature world completion or invitation")
        reactor = events["reactor"]
        check(snap("reactor") and int(reactor["tick"]) < int(kill["tick"]), "Missing separate IC2 window")
        result["reactorLoss"] = maximum - float(reactor["hp"])
        check(reactor["phase"] == "1" and reactor["scar"] == "true" and result["reactorLoss"] == maximum // 10,
              "Missing nonlethal IC2 hit")
        check(first["vaults"] == "0" and kill["vaults"] == "10" and kill["bound"] == kill["confined"] == "true",
              "Missing vault unlock or confinement")
        check(events["outside-lock"]["inside"] == "false" and events["recalled"]["inside"] == "true"
              and all(r["confined"] == r["bound"] == r["arenaSpawn"] == "true" for r in native
                      if r["step"] == "RETALIATE"), "Did not recall across the retaliation interval")
    if code == "do-01":
        check(kill["archiveOutcome"] == "released", "Missing archive completion or pedestal release")
        check(kill["vaults"] == "10" and kill["confined"] == kill["arenaSpawn"] == kill["bound"] == "false",
              "Stale confinement or lost rewards")
        result["sentenceCheck"] = sentences
        if sentences:
            verdict(native, result, check)
            check(snap("verdict") and snap("respawn"), "Missing judgment or return film")
            check("respawn" in events and events["respawn"]["inside"] == events["respawn"]["bound"] == "true"
                  and events["respawn"]["body"] == first["body"] and any(r["alive"] == "false" for r in client),
                  "No bound player return")


def review_route(root, rate, align, start, length, ffmpeg, encode, rows):
    if align != 4 or rate not in (44100, 48000):
        raise ValueError("Expected 16-bit stereo OpenAL mix")
    plan = json.loads((root / "plan.json").read_bytes())
    result = dict(pcmRate=rate, runId=plan["runId"], scenes={}, windows={}, errors=[])
    try:
        size = tuple(map(int, (root / "viewport.txt").read_text().split()))
        native, client, frames, sounds = [rows(root, "passage-" + kind)
                                          for kind in ("server", "client", "frames", "sounds")]
        series = collections.defaultdict(list)
        for frame in frames:
            series[frame["clip"]].append(frame)
        for name, window in series.items():
            try:
                result["windows"][name] = clip(root, window, rate, align, start, length, size, ffmpeg, encode)
            except (ValueError, OSError) as e:
                result["windows"][name] = dict(unavailable=str(e))
        windows = {k: v for k, v in result["windows"].items() if "start" in v}
        if not sounds or not any(w["peak"] > 32 for w in windows.values()):
            result["errors"].append("Missing active sound events or PCM")
        codes = plan["shots"] + (["do-01"] if "do-02" in plan["shots"] else [])
        for code in codes:
            receipt = result["scenes"][code] = dict(soundEvents=sum(s["cue"].startswith(code + "-")
                                                                     for s in sounds))
            try:
                inspect(code, [r for r in native if r["code"] == code], [r for r in client if r["code"] == code],
                        receipt, plan["sentences"], windows)
            except (KeyError, ValueError, IndexError) as err:
                receipt["issues"].append("Missing evidence " + str(err))
            if receipt["issues"]:
                result["errors"].append(code)
            print(code, receipt, flush=True)
        if "do-02" in codes:
            vaults = rows(root, "passage-vaults")
            sets = collections.defaultdict(set)
            for row in vaults:
                if row["tier"] == "5" and row["claimed"] == "false":
                    sets[row["ready"]].add((row["id"], row["x"], row["y"], row["z"]))
            result["vaults"] = sorted(sets["true"])
            if len(sets["true"]) != 10 or sets["false"] != sets["true"]:
                result["errors"].append("Vault ring mismatch")
            first = next((r for r in native if r["code"] == "do-02" and r["event"] == "kill"), None)
            reply = next((r for r in native if r["event"] == "retaliate"), None)
            if first and reply:
                result["retaliationTicks"] = int(reply["tick"]) - int(first["tick"])
            if not (first and reply and first["owner"] == reply["owner"] and first["body"] != reply["body"]
                    and 240 <= result["retaliationTicks"] <= 260):
                result["errors"].append("Retaliation timing or ownership")
    except (OSError, ValueError) as exc:
        result["errors"].append(str(exc))
    (root / "passage-review.json").write_text(json.dumps(result, indent=2), encoding="utf-8")
    if result["errors"]:
        raise ValueError(f"See passage-review.json for {result['errors']}")
