# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
"""RoyalFilm score route. Read original resources and the unmodified OpenAL mix only."""
from __future__ import annotations

from bisect import bisect_right
import contextlib
import csv
import hashlib
import io
import json
from pathlib import Path
import sys

import numpy as np
import soundfile as sf

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "prosperity"))
from verify_combat_audio import BANK, RESOURCES, check, score_probes

NAMES = {"dc-02": "colossus", "dc-08": "hive", "dc-10": "silent_king",
         "do-02": "antimeme", "do-01": "court"}


def reference(code):
    return RESOURCES / BANK / "music" / (NAMES[code] + ".ogg")


def plan_scores(subset):
    wanted = subset or ["dc-02", "dc-08", "dc-10", "archive"]
    check(len(set(wanted)) == len(wanted), "Duplicate scene")
    result = []
    for code, label in NAMES.items():
        if ("archive" if code.startswith("do-") else code) not in wanted:
            continue
        source = reference(code)
        info = sf.info(source)
        check(info.format == "OGG" and 60 <= info.duration <= 115, f"Expected the full track at {source}")
        result.append(dict(code=code, track=f"gtsr:{label}.battle", periodMs=round(info.duration * 1000),
                           sha256=hashlib.sha256(source.read_bytes()).hexdigest()))
    return result


def rows(root, name):
    with (root / (name + ".tsv")).open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def keyframes(root, frames):
    from PIL import Image

    width, height = map(int, (root / "viewport.txt").read_text().split())
    size = width * height * 4
    check(0 < len(frames) <= 260 and (root / "score.bgra").stat().st_size == size * len(frames),
          "Missing or truncated sparse frame")
    dest = root / "frames"
    dest.mkdir(exist_ok=True)
    with (root / "score.bgra").open("rb") as raw:
        for i, meta in enumerate(frames):
            check(int(meta["frame"]) == i, "Invalid sparse frame index")
            image = Image.frombytes("RGBA", (width, height), raw.read(size), "raw", "BGRA", 0, -1)
            image.convert("RGB").save(dest / f"{i:03d}.jpg", quality=92, subsampling=0)


def amplitude_probe(track, path):
    """Matched gain of this score only, independent of footsteps, guards and release stingers."""
    # Every source uses its native rate. Compare at 6 kHz, allowing for the position of
    # the OpenAL buffer, decoder latency and clock slip across an earlier splice.
    hz = 6000

    def mono(pcm, rate):
        t = np.arange(len(pcm) * hz // rate) * (rate / hz)
        return np.interp(t, np.arange(len(pcm)), pcm.mean(axis=1))

    ref = mono(*sf.read(track, always_2d=True, dtype="float32"))
    duration = len(ref) / hz

    def gain(at, began, width=.55):
        with sf.SoundFile(path) as mix:
            mix.seek(round(at * mix.samplerate))
            clip = mono(mix.read(round(width * mix.samplerate), always_2d=True, dtype="float32"), mix.samplerate)
        n = len(clip)
        check(n >= hz * .44, "Truncated post-roll")
        a = round((at - began) % duration * hz) - hz // 2
        search = ref[np.arange(a, a + n + hz) % len(ref)]
        energy = np.r_[0., np.cumsum(search ** 2)]
        power = np.maximum(1e-10, energy[n:] - energy[:-n])
        corr = np.correlate(search, clip) / np.sqrt(power)
        pos = int(np.argmax(corr))
        confidence = corr[pos] / max(1e-8, np.linalg.norm(clip))
        return round(float(corr[pos] / np.sqrt(power[pos])), 4) if confidence >= .18 else 0.

    return gain


def assess(item, result, mix, clock, evidence):
    code, track = item["code"], item["track"]
    clients, servers, music, frames = evidence
    observed = [r for r in clients if r["code"] == code]
    native = [r for r in servers if r["code"] == code]
    events = [r for r in music if r["sound"] == track and r["type"] == "event"]
    result["errors"] = []

    def expect(ok, message):
        if not ok:
            result["errors"].append(message)

    def span(name):
        data = [r for r in observed if r["step"] == name]
        check(data, f"Missing client window {name}")
        return data

    def playing(r):
        return r["playing"] == "true" and r["track"] == track

    def full(r):
        return playing(r) and float(r["volume"]) > .56

    def inactive(entries):
        return all(int(r["live"]) == 0 and int(r["score"]) == 0 for r in entries[-15:])

    check(events and native and observed, "Missing event or live site")
    owners = {r["owner"] for r in native}
    result["owner"] = native[0]["owner"]
    expect(len(owners) == 1, "Site changed")
    expect(all(e["category"] == "MASTER" and e["result"] == "allowed" and float(e["master"]) > 0
               and not float(e["music"]) for e in events), "Category, master, music or admission changed")
    expect(not any(int(r["live"]) > 1 or int(r["live"]) and r["track"] != track for r in observed),
           "Overlapping or foreign score")
    expect(all(not float(r["music"]) for r in observed), "Music category changed")
    wall = [int(r["wallMs"]) for r in observed]
    for event in music:
        at = int(event["wallMs"])
        if wall[0] <= at <= wall[-1] and event["sound"].startswith("minecraft:music."):
            sample = observed[bisect_right(wall, at) - 1]
            if int(sample["score"]) or (playing(sample) and float(sample["volume"]) > 0):
                expect(event["result"] == "blocked", "Vanilla music admitted in battle")
    source = reference(code)
    check(hashlib.sha256(source.read_bytes()).hexdigest() == item["sha256"], "Reference changed since launch")
    period = sf.info(source).duration
    began = clock(events[0])
    result.update(period=period, start=began, events=[clock(e) for e in events], loops=[])
    check(round(period * 1000) == item["periodMs"], "Source duration mismatch")
    play, mute, restore = span("PLAY"), span("MUTE"), span("RESTORE")
    first = [r for r in observed if r["step"] in ("ENTER", "PLAY") and playing(r)]
    expect(float(events[0]["volume"]) <= .02 and any(.08 < float(r["volume"]) < .51 for r in first)
           and full(play[-1]), "Incomplete entry ramp")
    expect(sum(int(r["score"]) > 0 and r["scene"] == code for r in play) >= len(play) * .99,
           "Unstable scene authority")
    expect(clock(mute[0]) >= began + period * 2 + 6, "Mute before both complete loops")
    match = score_probes(source)
    gain = amplitude_probe(source, mix)
    result["audibleWindows"] = [
        dict(at=offset, gain=max(gain(began + offset + delta, began) for delta in (0, 1.0)))
        for offset in range(10, int(period * 2), 15) if abs(offset - period) > 2]
    expect(all(mark["gain"] > .035 for mark in result["audibleWindows"]), "Missing score away from seam")
    recovered = set()
    for e in events[1:]:
        if clock(e) >= clock(mute[0]):
            break
        elapsed = clock(e) - began
        cycle = round(elapsed / period)
        expect(cycle in (1, 2) and cycle not in recovered and abs(elapsed - cycle * period) <= .5
               and float(e["volume"]) > .56, f"Unexpected restart at {elapsed:.3f}s")
        recovered.add(cycle)
    result["decoderRecovery"] = sorted(recovered)
    for cycle in (1, 2):
        seam = began + period * cycle
        line = io.StringIO()
        try:
            with contextlib.redirect_stdout(line):
                match(mix, seam)
        except ValueError as err:
            expect(False, str(err))
        around = [r for r in frames if r["window"] == f"{code}-SEAM{cycle}" and abs(clock(r) - seam) < 1.6]
        result["loops"].append(dict(at=seam, measured=line.getvalue().strip(),
                                    frames=[int(r["frame"]) for r in around]))
        expect(any(clock(r) < seam for r in around) and any(clock(r) > seam for r in around),
               f"No bracketing snapshots at seam {cycle}")

    # MASTER=0 silences the entire driver. Elsewhere compare just the requested score.
    expect(all(float(r["master"]) == 0 for r in mute) and all(int(r["live"]) == 0 for r in mute[-10:]),
           "Muted source remained live")
    with sf.SoundFile(mix) as stream:
        at = clock(mute[0]) + .8
        check(clock(mute[-1]) - at >= .9, "Mute interval too short")
        stream.seek(round(at * stream.samplerate))
        pcm = stream.read(round(.85 * stream.samplerate), dtype="float32")
        check(len(pcm) > .8 * stream.samplerate, "Short mute PCM")
        result["muteRms"] = float(np.sqrt(np.mean(pcm ** 2)))
        expect(result["muteRms"] < 1.5e-4, "Master mute leaked PCM")
    resumed = [e for e in events if clock(mute[-1]) <= clock(e) <= clock(restore[-1])]
    check(len(resumed) == 1, "Expected one restore start")
    second = clock(resumed[0])
    expect(float(resumed[0]["volume"]) <= .02 and full(restore[-1]) and float(restore[-1]["master"]) == .8,
           "Restore source or gain wrong")
    levels = result["matchedGain"] = {
        "early": gain(began + .08, began),
        "full": max(gain(began + t, began) for t in (3., 4., 6.)),
        "restored": max(gain(second + t, second) for t in (2.6, 3.4, 4.2)),
    }
    expect(levels["full"] > .05 and levels["early"] < .65 * levels["full"], "No audible start ramp")
    expect(levels["restored"] > .05, "No restore PCM")
    if code.startswith("dc-"):
        out, back, fade, again = [span(k) for k in ("OUT", "BACK", "FADE", "REENTER")]
        route = []
        for name, key, state in (("OUT", 1, "false"), ("BACK", 2, "true"), ("FADE", 1, "false"),
                                 ("REENTER", 2, "true")):
            trail = [r for r in native if r["step"] == name]
            check(trail, f"Missing server crossing {name}")
            delta = float(trail[-1]["x"]) - float(trail[0]["x"])
            expect((delta if key == 1 else -delta) > 3 and trail[-1]["inside"] == state
                   and any(int(r["keys"]) == key for r in trail), "Not a walked crossing " + name)
            route.append(dict(step=name, dx=round(delta, 3), inside=state == "true"))
        result["walk"] = route
        low = min(float(r["volume"]) for r in out + back)
        expect(0 < low < .56 and full(back[-1]) and restore[-1]["instance"] == back[-1]["instance"]
               and all(playing(r) for r in out + back), "Short retrace lost its source or gain")
        expect(inactive(fade), "Full walk-out failed to clear score")
        replay = [e for e in events if clock(again[0]) <= clock(e) <= clock(again[-1])]
        # The client may change worlds before the server's next HOME step reaches this recorder.
        first_home = next((i for i, r in enumerate(again) if r["world"] != play[-1]["world"]), len(again))
        if first_home < len(again):
            home_world = span("HOME")[-1]["world"]
            expect(all(r["world"] == home_world and not int(r["score"]) and not int(r["live"])
                       for r in again[first_home:]), "Stale stream during dimension change")
        expect(len(replay) == 1 and first_home > 0 and full(again[first_home - 1])
               and again[first_home - 1]["instance"] != back[-1]["instance"], "No fresh stream on return")
        if replay:
            third = clock(replay[0])
            levels["reentered"] = max(gain(third + t, third) for t in (2.5, 3.2))
            expect(levels["reentered"] > .05, "No return PCM")
        quiet = fade
        expect(len(events) == 3 + len(recovered), "Extra event around crossing")
    else:
        expect(any(r["confined"] == "true" for r in native if r["step"] == "PLAY"), "Unbound plaza")
        release = [r for r in native if r["step"] == "RELEASE"]
        expect(release and all(r["confined"] == "false" and int(r["strikes"]) > 0 for r in release),
               "Missing normal release")
        if code == "do-01":
            expect(any(int(r["keyCount"]) == 1 for r in native), "No unconsumed pedestal key")
        quiet = span("RELEASE")
        expect(inactive(quiet), "No complete release")
        expect(len(events) == 2 + len(recovered), "Unexpected score on the plaza")

    departing = [r for r in quiet if r["score"] == "0" and playing(r)]
    expect(len(departing) >= 25 and any(.06 < float(r["volume"]) < .48 for r in departing)
           and float(departing[-1]["volume"]) < .08, "Missing native decay")
    if departing:
        t = clock(departing[0])
        levels["decay"] = gain(t + 1.3, second)
        levels["tail"] = gain(clock(quiet[-1]) - .9, second)
        expect(levels["tail"] < max(.02, .12 * levels["restored"]), "Native score in exit tail")
    if code != "do-02":
        home = span("HOME")
        expect(home[-1]["world"] != play[-1]["world"] and inactive(home), "Dimension exit failed")
        if code.startswith("dc-") and replay:
            levels["home"] = gain(clock(home[-1]) - .9, third)
            expect(levels["home"] < max(.02, .12 * levels["restored"]), "Score persisted across dimension")


def review(root, rate, align, start, length):
    check(align == 4 and rate in (44100, 48000), "Expected native OpenAL 44.1 or 48 kHz stereo PCM")
    recorded = rows(root, "score-clock")
    check(len(recorded) == 1 and tuple(int(recorded[0][k]) for k in ("rate", "align", "start")) == (rate, align, start),
          "Live capture clock does not match finalized WAVE header")
    plan = json.loads((root / "plan.json").read_bytes())
    clock = lambda row: (int(row["waveBytes"]) - start) / (align * rate)
    mix = root / "game.wav"
    evidence = [rows(root, name) for name in ("score-client", "score-server", "music", "score-frames")]
    result = dict(runId=plan["runId"], pcmRate=rate, pcmFrameBytes=align, pcmStart=start,
                  seconds=length / (rate * align), scores={}, errors=[])
    try:
        keyframes(root, evidence[-1])
    except (OSError, ValueError, ImportError) as e:
        result["errors"].append(str(e))
    for item in plan["shots"]:
        code = item["code"]
        measure = result["scores"][code] = {}
        try:
            assess(item, measure, mix, clock, evidence)
        except (ValueError, OSError, IndexError, KeyError) as e:
            measure["errors"].append(str(e))
        if measure["errors"]:
            result["errors"].append(code)
        print(code, measure, flush=True)
    if "do-01" in result["scores"]:
        order = [r["code"] for r in evidence[1] if r["owner"] == result["scores"]["do-01"].get("owner")]
        if not order or order[0] != "do-02" or order[-1] != "do-01":
            result["errors"].append("Not the same plaza")
    (root / "score-review.json").write_text(json.dumps(result, indent=2, ensure_ascii=False), encoding="utf-8")
    check(not result["errors"], "Inspect score-review.json and raw receipts for " + repr(result["errors"]))
