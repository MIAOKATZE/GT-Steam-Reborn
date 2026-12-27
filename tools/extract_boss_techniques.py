#!/usr/bin/env python3
"""Freeze the formula book into a test fixture. No game assets or runtime resources are generated."""
from __future__ import annotations

import argparse
import csv
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GOLDEN = ROOT / "src/test/resources/encounter/techniques.json"
# Book numbers are editorial. Persistent slots also name the HUD labels and the animation network edges.
SLOTS = {f"{prefix}{i}": i for prefix, cap in (("F", 11), ("H", 14), ("K", 12), ("M", 11), ("C", 15))
         for i in range(1, cap + 1) if (prefix, i) != ("K", 10)}
SLOTS.update(F2=3, F3=2, K3=8, K6=7, K7=6, K8=3, K11=10)
CAST = ("name", "clip", "frames", "old", "p", "rest", "castLen", "len", "amount", "species", "lots", "boost",
        "threshold", "exclusive", "priority", "reduction", "immuneShock", "status")
EVENT = ("fx", "a", "t", "b", "group", "kind", "dmg", "tag", "result", "support", "cue", "terrain",
         "hatch", "hp", "tickDamage", "interval", "area")


def select(row, fields):
    return {key: row[key] for key in fields if key in row}


def rules(move, note):
    """Only keep extra timing and ownership facts missing from the event table."""
    key = move["key"]
    extra = {}
    if move.get("causal"):
        # The wound and subsequent purely visual strike must never become two damage events.
        match = re.search(r"(\d+) 刻受 (\d+) 点，(\d+) 刻", note)
        if not match or tuple(map(int, match.groups()[:2])) != (move["first"], move["amount"]):
            raise ValueError(f"{key}: causal event and notes disagree")
        extra["visual"] = int(match[3])
    if key == "F3":
        extra["missExposure"] = int(re.search(r"暴露 (\d+) 刻", move["note"])[1])
    elif key == "F11":
        extra["gripFrames"] = list(map(int, re.search(r"第 ([\d、]+) 刻逐帧", note)[1].split("、")))
    elif key == "K3":
        pins = list(map(int, re.findall(r"\d+", note)))
        grab, turn, inverted, fall, drop, righting, upright, first, second, protection = pins
        if [(grab, first), (drop, second)] != [(e["t"], e["dmg"]) for e in move["e"]]:
            raise ValueError("K3: mismatched catch or drop")
        extra.update(turn=turn, inverted=inverted, fall=fall, righting=righting, upright=upright,
                     protection=protection, height=float(re.search(r"落差 ([.\d]+)", move["e"][1]["shape"])[1]))
    elif key == "K11":
        gather, high, height, sealed, impact = map(int, re.findall(r"\d+", note))
        if [gather, impact] != [e["t"] for e in move["e"][-2:]]:
            raise ValueError("K11: mismatched capture or impact")
        extra.update(gather=gather, high=high, height=height, sealed=sealed)
    elif key == "C11":
        stop, suspended, resume, amount = map(int, re.findall(r"\d+", note))
        if (resume, amount) != (move["first"], move["amount"]):
            raise ValueError("C11: mismatched stasis strike")
        extra.update(stop=stop, suspended=suspended)
    elif key == "C5":
        start, first, last, interval, damage, total = map(int, re.findall(r"\d+", note))
        e = move["e"][0]
        if (start, interval, damage, total) != (e["t"], e["interval"], e["tickDamage"], move["amount"]):
            raise ValueError("C5: mismatched periodic damage")
        extra.update(firstTick=first, lastTick=last)
    elif key == "H9":
        delay, slow, fade = map(int, re.findall(r"\d+", note))
        extra.update(delay=delay, slowPercent=slow, fade=fade)
    elif key in ("H1", "H12"):
        extra.update(pool="DR18", limit=48)
    elif key == "H11":
        extra.update(pool="DR09", limit=4)
    elif key == "K9":
        extra.update(limit=int(re.search(r"(\d+)→1", note)[1]), once=True, allowed=re.findall(r"K\d+", note))
    if any(e.get("tag") == "余火" for e in move["e"]):
        extra["fire"] = {"hits": 3, "interval": 20, "damage": 4}
    return extra


def lock(move, e):
    if e.get("bound"):
        return "captive"
    if e.get("locked"):
        return "lifeAtStop" if move.get("stasis") else "actor"
    if e["fx"] == "verdictDrop":
        return "captiveOrArea"
    if move["key"] in ("H5", "H10"):
        return "survivors"
    if move["key"] in ("C5", "C13"):
        return "party"
    return "cue" if e.get("cue") else "area"


def extract(folder):
    source = json.loads((folder / "plan-data.json").read_text(encoding="utf-8-sig"))
    notes = {}
    for line in (folder / "plan-notes.txt").read_text(encoding="utf-8-sig").splitlines():
        if not line.strip():
            continue
        key, _, _, _, rule = line.split("|")
        if key in notes:
            raise ValueError(f"duplicate note {key}")
        notes[key] = rule
    data = {}
    for m in source["items"]:
        key = m["key"]
        if key in data:
            raise ValueError(f"duplicate cast {key}")
        row = {"slot": SLOTS[key], **select(m, CAST)}
        if "cd" in m or "cooldown" in m:
            row["cooldown"] = m.get("cd", m.get("cooldown"))
        row.update(rules(m, notes.pop(key)))
        events = []
        for e in m["e"]:
            if e["t"] - e["w"] != e["a"] or e["t"] + e["n"] - 1 != e["b"]:
                raise ValueError(f"{key}: inconsistent inclusive event bounds")
            events.append({"lock": lock(m, e), **select(e, EVENT)})
        row["events"] = events
        data[key] = row
    if notes:
        raise ValueError("unmatched formula notes")
    return data


def read_book(source):
    if source.is_dir():
        return extract(source)
    raw = source.read_text(encoding="utf-8-sig")
    prefix = "window.GTSR_INDEX="
    if not raw.startswith(prefix):
        return json.loads(raw)
    # The offline comparison embeds the same combat data with extra playback and navigation keys.
    skills = json.loads(raw[len(prefix):].rstrip().removesuffix(";"))["skills"]
    for key, row in skills.items():
        if row.pop("key") != key:
            raise ValueError(f"{key}: mismatched replay key")
        for field in ("k", "role", "tip", "eye"):
            row.pop(field)
    return skills


def validate(data):
    """The original design and the revised battle book can have different pulse counts."""
    if set(data) != set(SLOTS):
        raise ValueError("expected the 62 named techniques")
    for key, row in data.items():
        if row["slot"] != SLOTS[key] or not row["events"]:
            raise ValueError(f"{key}: wrong slot or missing events")
        for event in row["events"]:
            if not 0 <= event["a"] <= event["t"] <= event["b"] < row["len"] or not event["area"]:
                raise ValueError(f"{key}: invalid window or missing area")
            if key == "C10" and event["b"] > event["t"]:
                if event.get("interval", 0) <= 0 or (event["b"] - event["t"]) % event["interval"]:
                    raise ValueError(f"{key}: last rift pulse is off the clock")


def encode(data):
    def compact(value):
        return json.dumps(value, ensure_ascii=False, allow_nan=False, separators=(",", ":"))

    return "{\n" + ",\n".join(f'  "{key}":{compact(row)}' for key, row in data.items()) + "\n}\n"


def write_axis(data, folder):
    """Local +Z is forward. Multiple samples of the same group are a single contact per player."""
    folder.mkdir(parents=True, exist_ok=True)
    fields = ("q", "x", "z", "i", "r", "w", "h", "a", "d")
    with (folder / "expected.csv").open("w", encoding="utf-8", newline="") as stream:
        out = csv.writer(stream)
        out.writerow(["key", "slot", "group", "lock", "warning", "tick", "zone", *fields, "amount", "kind"])
        for key in SLOTS:
            m = data[key]
            for event in m["events"]:
                step = event.get("interval", 1) if key == "C10" else 1
                for tick in range(event["t"], event["b"] + 1, step):
                    progress = (tick - event["t"]) / max(1, event["b"] - event["t"])
                    for n, zone in enumerate(event["area"]):
                        live = dict(zone)
                        for k, end in zone.get("to", {}).items():
                            live[k] = round(zone[k] + (end - zone[k]) * progress, 9)
                        out.writerow([key, m["slot"], event["group"], event["lock"], event["a"], tick, n,
                                      *(live.get(k, "") for k in fields), event["dmg"], event["kind"]])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=GOLDEN,
                        help="JSON, offline replay index, or legacy formula folder. Defaults to the current fixture.")
    parser.add_argument("--check", action="store_true", help="Compare the input to the committed test fixture.")
    parser.add_argument("--axis", type=Path, help="Export reference samples for all 62 casts.")
    args = parser.parse_args()
    data = read_book(args.source)
    validate(data)
    text = encode(data)
    if args.check or args.source == GOLDEN:
        if GOLDEN.read_text(encoding="utf-8") != text:
            raise SystemExit(f"{GOLDEN} differs from the formula book")
    else:
        GOLDEN.parent.mkdir(parents=True, exist_ok=True)
        GOLDEN.write_bytes(text.encode("utf-8"))
    if args.axis:
        write_axis(data, args.axis)
    events = sum(len(m["events"]) for m in data.values())
    print(f"{len(data)} techniques, {events} events, {len(SLOTS)} active slots")


if __name__ == "__main__":
    main()
