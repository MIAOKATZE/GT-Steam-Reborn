"""Independent TestLab observations for the five arenas. The server receives only the requested take IDs."""
from __future__ import annotations

import json
import math
import re
from itertools import groupby
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MOVES = json.loads((ROOT / "src/test/resources/encounter/techniques.json").read_bytes())
CODES = dict(zip("FHKMC", ("dc-02", "dc-08", "dc-10", "do-02", "do-01")))
FULL = dict(zip("FHKMC", (160000, 100000, 240000, 500000, 999000)))
# The switch of perspective uses the NEXT natural cast, with both players carrying the previous mark.
ORDER = (*MOVES, "C11-side")
PREPARE = 170


def require(ok, detail):
    if not ok:
        raise ValueError(detail)


def cues():
    score = (ROOT / "src/main/java/com/miaokatze/gtsr/client/echo/TechniqueScore.java").read_text("utf8")
    # Extract the first audible windup and first distinct contact for an ordinary cast. The original
    # nine also have hand-picked signature events (the blade's wound, the resume after silence, etc.).
    result = {}
    for key, section in re.findall(r"(?ms)^    ([FHKMC]\d+)\((.*?)(?=^    (?:[FHKMC]\d+\(|enum ))", score):
        names = re.findall(r'cue\(\s*(\d),\s*(\d+),\s*\d+,\s*At\.\w+,\s*"([a-z0-9._-]+)"', section)
        if not names:
            continue
        first = names[0][2]
        contact = next((name for stage, index, name in names if stage == '1' and index == '0' and name != first), None)
        result[key] = (first, contact) if contact else (first,)
    require(set(result) == set(MOVES), sorted(set(MOVES) ^ set(result)))
    return result


def select(filter_text, originals):
    wanted = tuple(filter_text.split(",")) if filter_text else ORDER
    require(wanted and len(set(wanted)) == len(wanted) and set(wanted) <= set(ORDER) | {"H12-clear"}, "Unknown or duplicate take")
    if "C11-side" in wanted:
        i = wanted.index("C11-side")
        require(i > 0 and wanted[i-1] == "C11", "C11-side must immediately follow C11")
    # The fixture keeps heat across takes. Only the core vent clears a molten strike.
    hot = False
    for key in wanted:
        if key in ("F5", "F7"):
            require(not hot, "Separate F5 and F7 with F6 to vent the foundry")
            hot = True
        elif key == "F6":
            hot = False
    sites = [k for k, _ in groupby(x[0] for x in wanted)]
    require(len(sites) == len(set(sites)), "Each site must be continuous")
    score = cues()
    old = {k: (impacts, signature) for k, _, _, _, impacts, signature in originals}
    result = []
    for key in wanted:
        move = MOVES[key.split("-")[0]]
        impacts, signature = old[key] if key in old else ((), score[key.split("-")[0]])
        result.append((key, CODES[key[0]], move["slot"], move["p"], impacts, signature))
    return tuple(result)


def beats(key):
    return MOVES[key.split("-")[0]]["events"]


def check_journey(key, row, viewers):
    """Cross-check the four native attacks against two independent client clocks and the actual health gates."""
    run, total = row["journey"], FULL[key[0]]
    require(run["victory"] and len(run["phases"]) == 4 and len(viewers) == 2, f"{key}: incomplete battle")
    require(run["maxHealth"] == total and run["round"] == row["roundAfter"]
            and all(run[c] == row[c] for c in ("entity", "uuid")), f"{key}: body replaced after reset")
    unlock = {case["slot"]: case["p"] for move, case in MOVES.items() if move[0] == key[0]}
    start, serials = run["start"], set()
    for number, phase in enumerate(run["phases"], 1):
        ref = f"{key} phase {number}"
        require(phase["phase"] == number and unlock.get(phase["skill"], 5) <= number, ref + ": locked attack")
        require(phase["serial"] > 0 and phase["serial"] not in serials, ref + ": replayed announcement")
        serials.add(phase["serial"])
        require(start <= phase["castAt"] <= phase["finishAt"] - 18 and phase["finishAt"] <= phase["hitAt"],
                ref + ": attack did not reach a visible pose")
        require(phase["hpBefore"] > phase["hpAfter"] == (4-number) * total / 4
                and phase["shiftTicks"] == (60 if number < 4 else 0), ref + ": bad phase transition")
        start = phase["hitAt"] + phase["shiftTicks"]
        for seen in viewers:
            frame = seen[f"phase{number}"]
            require(all(frame[c] == run[c] for c in ("entity", "uuid"))
                    and all(frame[c] == phase[c] for c in ("skill", "serial"))
                    and frame["age"] >= 12 and frame["hp"] > 0, ref + ": different client cast")
    prefix = key[0]
    require(run["ledger"] and run["achievement"] == "defeat." + CODES[prefix]
            and run["relic"] and run["drops"] == 1, f"{key}: missing or duplicate victory reward")
    require(run["deathTicks"] > 0 and run["end"] - start >= run["deathTicks"], f"{key}: premature victory")
    if prefix in "HK":
        last = run["phases"][-1]
        count = last["shield"]
        require((11 <= count <= 48 if prefix == "H" else count == 50) and run["kills"] >= count
                and last["castAt"] < last["shieldAt"] <= last["hitAt"], f"{key}: incomplete escort")
        require(last["shieldAt"] <= last.get("transferBlocked", -1) <= last["hitAt"],
                f"{key}: missing shield-bearer transfer check")
        if prefix == "H":
            require([p["skill"] for p in run["phases"]] == [1, 8, 7, 12],
                    f"{key}: expected workers, medusae, hard eggs, then swarm after the deliberate clears")
            require(last["shieldAt"] - last["chorusAt"] == 40, f"{key}: wrong chorus lead")


def check_mechanics(k, row):
    def check(ok, reason):
        require(ok, f"{k}: {reason}")

    def at(t):
        return row[k + "at" + str(t)]

    if k[0] == "F":
        e = beats(k)[0]
        for beat in beats(k):
            sample = row.get("foundry" + str(beat["t"]))
            check(sample and len(sample) == 6 and all(map(math.isfinite, sample)),
                  f"missing chassis sample at contact {beat['t']}")
        start = row["foundry" + str(e["t"])]
        if k in ("F2", "F6"):
            end = e["b"] if k == "F2" else MOVES[k]["exposeAt"] + MOVES[k]["exposure"] - 1
            last = row["foundry" + str(end)]
            cleared = row["foundry" + str(end + 1)]
        if k == "F2":
            check(start[3] == last[3] == 1 and cleared[3] == 0, "armour window")
        if k == "F6":
            check(start[5] == 55 and last[5] == 1 and cleared[5] == 0, "core window")
        if k == "F9":
            check(math.dist(row["foundry0"][:3], start[:3]) > 8, "winch failed to pull the chassis")
    if k == "H12-clear":
        check(row["H12at181"]["roster"] == 48 and row["sweep200"] == [48, 48, 0]
              and row["sweep312"] == [0, 0, 0], "missing cohort or unfinished death clocks")
    if k in ("H1", "H8", "H11", "H12"):
        species, number = {"H1": ("workers", 8), "H8": ("water", 10), "H11": ("guards", 4),
                           "H12": ("workers", 48)}[k]
        last = at(MOVES[k]["castLen"])
        check(last[species] == last["roster"] == number, last)
    if k == "H5":
        check(at(39)["blessed"] == 0 and at(40)["blessed"] == 5 and at(242)["blessed"] == 0, "blessing")
    if k == "H7":
        check(at(89)["eggs"] == 15 and row["H7kill122"] and at(122)["eggs"] == 14, "egg break")
        check(at(247)["worms"] == 0 and at(249)["worms"] == 4 and at(269)["worms"] == 9
              and at(289)["worms"] == 14 and at(289)["eggs"] == 0, "three 200-tick clutches")
    if k == "H9":
        check(any(v["silk"] for key, v in row.items() if key.startswith("H9at")) and not at(128)["silk"], "web")
    if k == "H10":
        check(at(40)["shield"] and at(40)["singing"] == 12, "all twelve allies must sing")
        for t in range(80, 200, 10):
            check(row[k + "kill" + str(t)] and at(t)["shield"] == (t < 190), f"kill at {t}")
        check(at(200)["roster"] == 0 and not at(200)["shield"], "last kill did not end chorus")
    if k in ("K2", "K4", "K12", "K3", "K11", "K8"):
        track = row["centiblocks"]
        start, finish = track[0], track[-1]
        check(all(p[:3] == start[:3] for p in track), "the seated king moved")
        if k in ("K2", "K4", "K12"):
            shift = math.hypot(finish[3] - start[3], finish[5] - start[5])
            intended = 508 if k == "K12" else 400
            check(abs(shift - intended) < 35 and abs(finish[4] - start[4]) <= 3, f"gravity travel {shift} cm")
        if k in ("K3", "K11"):
            rise = max(p[4] for p in track) - start[4]
            check(abs(rise - (750 if k == "K3" else 1110)) <= 2 and finish[4] == start[4],
                  f"lift or release failed, feet rose {rise} cm")
        if k == "K8":
            check(not row["damage"] and not row["royal0"]["exposed"] and row["royal124"]["exposed"]
                  and row["royal193"]["exposed"], "missed meteor must leave a counter window")
    if k == "K7":
        zones, track = row["zones"], row["centiblocks"]
        check(len(zones) == len(beats(k)) == 7, "each nail must be locked exactly once")
        for i, (zone, event) in enumerate(zip(zones, beats(k))):
            t = event["a"]
            check(zone[:2] == [t, i] and math.isclose(zone[8], event["area"][0]["r"]),
                  f"wrong nail index, tick or radius at {t}")
            # The player may tick just before or after the caster. The recorder rounds to centimetres.
            distance = min(math.hypot(zone[3] - p[3] / 100, zone[5] - p[5] / 100) for p in track[t-1:t+1])
            check(distance <= .01, f"nail {i+1} missed the moving target by {distance:.3f} at lock")
        check(max(math.hypot(z[3] - zones[0][3], z[5] - zones[0][5]) for z in zones) > 2,
              "strafe did not exercise tracking")
    if k == "K9":
        check(row["oath39"]["dormant"] == row["oath40"]["living"] == 50 and row["oath40"]["dormant"] == 0,
              "wake all fifty seats exactly once")
        seats = set()
        for i in range(50):
            seat = row[f"oath{250+2*i}"]
            seats.add(seat["seat"])
            check(seat["dead"] and seat["after"] == 49-i and seat["stillSealed"] == (i < 49), seat)
        check(len(seats) == 50 and not row["oath350"]["sealed"], "royal shield outlived the last guard")
    if k in ("M2", "M3", "M9"):
        m = row[k + "hit60"]
        if k == "M2":
            check(m["immune"] and not m["tremor"] and m["eyeBefore"] - m["eyeAfter"] == 180, m)
        elif k == "M3":
            check(m["eyeBefore"] == m["eyeAfter"] and m["shooterBefore"]-m["shooterAfter"] == 8
                  and not (m["filmAfter"] & 16), m)
        else:
            for t, delta in zip((60, 120, 180, 360), (500, 500, 200, -500)):
                m = row[k + "hit" + str(t)]
                check(m["eyeAfter"] - m["eyeBefore"] == delta, m)
    if k == "C5":
        check(at(47)["marks"] == at(209)["marks"] == 0 and at(85)["skill"] == 0
              and at(209)["remaining"] == 0, "heat must outlive the casting slot without adding marks")
    if k == "C13":
        for t in (39, 40, 77, 220, 439, 440, 441):
            expected = 440 - t if 40 <= t < 440 else 0
            check(at(t)["level"] == (2 if expected else 0) and at(t)["remaining"] == expected
                  and not at(t)["marks"], f"400-tick slow at {t}: {at(t)}")

def check_damage(k, row):
    """Drops triggered by the caster must match one authored window and group.
    Brood creatures and guards use ordinary MC attacks and have their own independent clocks."""
    for actor in ("pilot", "watch"):
        hits = [h for h in row["damage"] if h["actor"] == actor]
        if k in ("H1","H5","H7","H8","H10","H11","H12","H12-clear","K9"):
            continue
        if k in ("F3","H2","K3","K11","M4","C4","C11","C11-side"):
            continue  # exact role-specific observations are checked by the caller
        if k == "C5":
            expected = [(t, t, 10) for t in range(68, 209, 20)]
        elif k == "C10":
            expected = [(t, t, e["dmg"]) for e in beats(k)
                        for t in range(e["t"], e["b"] + 1, e.get("interval", 1))]
        elif k == "M3":
            expected = [(60, 60, 8)] if actor == "pilot" else []
        else:
            expected = [(e["t"], e["b"], e["dmg"]) for e in beats(k) if e["dmg"]]
        ember = MOVES[k].get("fire")
        if ember:
            # Only the first physical contact lights slag. Hammer and collapse aftershocks cannot ignite.
            hot = expected if k == "F7" else expected[:1]
            ignition = min((h["age"] for h in hits if any(lo <= h["age"] <= hi and abs(h["amount"] - dmg) < .01
                                                          for lo, hi, dmg in hot)), default=None)
            if ignition is not None:
                for i in range(1, 1 + ember["hits"]):
                    t = ignition + i * ember["interval"]
                    expected.append((t, t, ember["damage"]))
        for hit in hits:
            matched = next((event for event in expected if event[0] <= hit["age"] <= event[1]
                            and abs(event[2] - hit["amount"]) < .01), None)
            require(matched is not None, f"{k}: mistimed, repeated or unlisted damage {hit}")
            expected.remove(matched)
        if k in ("C5", "F5") or actor == "pilot" and k in ("F1", "F7", "F10", "F11", "M3", "M5", "M7", "M11"):
            require(not expected, f"{k}: missing hits {expected} on {actor}")
        elif ember:
            require(not any(dmg == ember["damage"] for _, _, dmg in expected),
                    f"{k}: incomplete burn sequence on {actor}")
    # A hitless demonstration is allowed only for utility, dodges and buffs.
    if any(event["dmg"] for event in beats(k)) and k not in ("K8",):
        require(row["damage"], f"{k}: no survival actor was struck")
