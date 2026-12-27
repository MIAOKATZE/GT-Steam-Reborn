"""Offline census for a completed prosperity_pair.py --lane techniques evidence directory.

Client frame spacing includes scheduling and presentation. Render time is CPU wall time
between Forge render events, not a GPU timer. Packet sizes are decoded payloads, not TCP.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
from collections import defaultdict
from pathlib import Path

CHANNELS = ("combat", "fiction", "encounter", "watch")
MOTION = ("position", "velocity")
NEARBY = ("otherMeta", "corpse", "movement", "worldSound")
SURROUNDING = ("nearVelocity", "otherPayload")
MATERIALS = ("stoneGL", "glassGL", "steelGL", "floorGL")
EXTRA_GL = ("courtGL", "lightGL")
LIGHT = ("lightAtlas", "lightVertices")
VOLUME = ("volumeDraws", "volumeSources", "volumeDropped", "stillCaptures", "stillPasses", "bladePasses")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def millis(values, divisor):
    series = sorted(values)
    n = len(series)
    require(n > 0 and series[0] >= 0, "No usable samples")
    return {"n": n, **{f"p{p}": round(series[math.ceil(p * n / 100) - 1] / divisor, 4)
                      for p in (50, 95, 99, 100)}}


def server_times(row):
    raw = row["tickMicros"]
    start = -row["firstSampleAge"]
    require(3 < start < len(raw) and len(raw) == start + row["end"] + 1, "Missing server ticks")
    changes = row.get("chunkChanges")
    growth = {}
    if changes is not None:
        require(changes and changes[0][0] == 0, "Missing initial loaded chunk count")
        last, previous = -1, 0
        for index, loaded in changes:
            require(last < index < len(raw) and loaded >= 0, "Invalid chunk count change")
            if index:
                growth[index] = loaded - previous
            last, previous = index, loaded
    peak = max(range(start, len(raw)), key=raw.__getitem__)

    def change(index):
        return growth.get(index, 0) if changes is not None else None

    # Exclude initial setup, then compare at most the two seconds preceding the announcement.
    return {"idle": millis(raw[max(3, start - 40):start], 1000),
            "action": millis(raw[start:], 1000),
            "peakAge": peak - start, "peakChunkDelta": change(peak),
            "overBudget": [[i - start, raw[i] / 1000, change(i)]
                           for i in range(start, len(raw)) if raw[i] > 50_000]}


def counter_delta(track, name, reload_at=None):
    # A resource reload starts a new set of GL programs *before* rendering the reported tick.
    # Traffic counters share the connection lifetime and must still be monotonic across that tick.
    previous = int(track[0][name])
    total = 0
    pending = name in (*MATERIALS, *EXTRA_GL, *LIGHT, *VOLUME) and reload_at is not None
    for frame in track[1:]:
        if pending and int(frame["skill"]) and int(frame["cast"]) >= reload_at:
            previous = 0
            pending = False
        value = int(frame[name])
        require(value >= previous, f"Decreasing counter {name}")
        total += value - previous
        previous = value
    require(not pending, "Missing frames after resource reload")
    return total


def material_counts(track, reload_at=None):
    # Archived runs before the light pass have no extra columns. Do not report them as zero.
    counters = MATERIALS
    if any(col in track[0] for col in (*EXTRA_GL, *LIGHT)):
        require(all(col in track[0] for col in (*EXTRA_GL, *LIGHT)), "Incomplete light pass counters")
        counters += EXTRA_GL
    return {k: counter_delta(track, k, reload_at) for k in counters}


def light_counts(track, reload_at=None):
    traced = any(key in track[0] for key in VOLUME)
    if traced:
        require(all(key in track[0] for key in (*LIGHT, *VOLUME)), "Incomplete volume counters")
    if LIGHT[0] not in track[0]:
        return {}
    optics = {k: counter_delta(track, k, reload_at) for k in LIGHT}
    draws = optics["lightAtlas"] + counter_delta(track, "lightGL", reload_at)
    count = optics["lightVertices"]
    require(count % 4 == 0 and count >= 4 * draws and bool(count) == bool(draws), "Invalid light pass")
    if traced:
        optics.update((k, counter_delta(track, k, reload_at)) for k in VOLUME)
        batches = optics["volumeDraws"]
        require(batches <= optics["volumeSources"] <= 24 * batches, "Invalid volume occupancy")
        require(optics["volumeDropped"] == 0, "World emitter overflow")
    return optics


def client_times(track, body, player):
    require(all(body[k] == player[k] for k in ("key", "uuid", "serial", "skill")), "Unrelated take")
    require(track and all(int(r["boss"]) == body["entity"] for r in track), "Different boss")
    require(all(int(a["ms"]) <= int(b["ms"]) for a, b in zip(track, track[1:])), "Clock reversed")
    live = [r for r in track if int(r["skill"]) > 0]
    require(live and all(int(r["skill"]) == body["skill"] for r in live), "Unexpected cast")
    t = int(live[0]["ms"])
    idle = [r for r in track if max(220, t - 2120) <= int(r["ms"]) <= t - 120]
    # Long-lived summons, status effects and corpses can outlast the casting animation.
    from_announcement = track[track.index(live[0]):]
    reads = [int(r["readNs"]) for r in track if int(r["readNs"])]
    require(bool(reads) == player["readback"], "Unexpected readback mode")

    def samples(field):
        return {k: millis((int(r[field]) for r in series if int(r[field]) > 0), 1_000_000)
                for k, series in [("idle", idle), ("action", live), ("take", from_announcement)]}

    # Old recordings have neither motion channel. Missing observations are not zeroes.
    channels = CHANNELS
    fields = {c + suffix for c in MOTION for suffix in "NB"}
    if fields.intersection(track[0]):
        require(fields.issubset(track[0]), "Incomplete player motion counters")
        channels += MOTION
    packet_count = {}
    if "packetN" in track[0]:
        # corpse is a strict subset of otherMeta. The connection-wide count is sampled once per frame.
        channels += NEARBY
        if any(c + x in track[0] for c in SURROUNDING for x in "NB"):
            channels += SURROUNDING
        require(all(c + x in track[0] for c in channels for x in "NB"), "Incomplete traffic counters")
        packet_count["incomingPackets"] = counter_delta(track, "packetN")
    traffic = {name: [counter_delta(track, name + x) for x in "NB"] for name in channels}
    if "corpse" in traffic:
        require(all(c <= m for c, m in zip(traffic["corpse"], traffic["otherMeta"])),
                "Death clock traffic must be a subset of nearby metadata")
    return {
        **packet_count,
        "options": {key: player.get(key) for key in
                    ("viewport", "fpsCap", "particles", "readback", "shaderPack", "camera", "fov")},
        "frame": samples("frameNs"), "render": samples("renderNs"),
        "read": millis(reads, 1_000_000) if reads else None,
        "windowMs": int(track[-1]["ms"]) - int(track[0]["ms"]),
        "traffic": traffic,
        "materials": material_counts(track, player.get("reload")),
        "optics": light_counts(track, player.get("reload")),
        "peak": {key: max(int(r[key]) for r in track) for key in ("dropped", "draws", "vertices", "culled", "tiles")},
    }


def summarize(root):
    def load(folder):
        return json.loads((folder / "report.json").read_text(encoding="utf-8"))

    run = load(root)
    require(run["lane"] == "techniques", "Expected --lane techniques")
    server = load(root / "server")
    clips = {}
    steps = [f"step-{i}" for i in range(100, 170) if f"step-{i}" in server]
    require(steps and steps == [f"step-{i}" for i in range(100, 100 + len(steps))], "Missing film step")
    for step in steps:
        row = server[step]
        key = row["key"]
        require(key not in clips, f"Duplicate clip {key}")
        clips[key] = {"serial": row["serial"], "server": server_times(row)}
    for actor in ("GtsrPilot", "GtsrWatch"):
        client = load(root / actor)
        grouped = defaultdict(list)
        with (root / actor / "film/diagnostics.tsv").open(encoding="utf-8", newline="") as stream:
            for frame in csv.DictReader(stream, delimiter="\t"):
                grouped["step-" + frame["step"]].append(frame)
        for step in steps:
            row = server[step]
            clips[row["key"]][actor] = client_times(grouped[step], row, client[step])
    return {"runId": run["runId"], "status": run["status"], "artifacts": run["artifacts"], "clips": clips}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path, help="Run directory containing report.json, GtsrPilot, GtsrWatch and server")
    print(json.dumps(summarize(parser.parse_args().root), indent=2, ensure_ascii=False))
