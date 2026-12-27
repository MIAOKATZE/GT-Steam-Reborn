"""Negative controls for the live film verifier. Mutate one observation per case."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import technique_cases as cases


class TechniqueObservations(unittest.TestCase):
    def test_hud_names_follow_saved_slots_even_when_the_book_renumbers_a_move(self):
        lang = cases.ROOT / "src/main/resources/assets/gtsr/lang/zh_CN.lang"
        labels = dict(line.split("=", 1) for line in lang.read_text("utf8").splitlines()
                      if line.startswith("echo.skill."))
        for key, move in cases.MOVES.items():
            label = f"echo.skill.{cases.CODES[key[0]]}.{move['slot']}"
            with self.subTest(move=key, hud=label):
                self.assertEqual(move["name"], labels[label])

    def test_indices_are_disjoint_and_reprise_requires_the_same_battle(self):
        names = list(cases.ORDER)
        names.insert(names.index("H12") + 1, "H12-clear")
        selected = cases.select(",".join(names), ())
        self.assertEqual(64, len(selected))
        self.assertEqual([item[0] for item in selected], names)
        self.assertLess(99 + len(selected), cases.PREPARE)
        self.assertLess(cases.PREPARE + len(selected) - 1, 255)
        self.assertEqual(len(cases.select("F7,F6,F5", ())), 3)
        for problem in ("F5,F7", "F7,F9,F5", "F6,F7,F5", "C11-side", "C11,C1,C11-side", "F1,H1,F2", "K10", "H8,H8", "C1,"):
            with self.subTest(problem=problem), self.assertRaises(ValueError):
                cases.select(problem, ())

    def test_continuous_battle_rejects_a_replacement_skipped_phase_or_replayed_frame(self):
        body = dict(entity=37, uuid="same")
        total = cases.FULL["K"]
        phases = []
        screens = {}
        for n in range(1, 5):
            before = total * (5-n) / 4
            phases.append(dict(phase=n, skill=1, serial=40+n, castAt=n*110, finishAt=n*110+28, hitAt=n*110+35,
                               hpBefore=before, hpAfter=before-total/4, shiftTicks=60 if n < 4 else 0))
            screens[f"phase{n}"] = dict(body, skill=1, serial=40+n, age=14, hp=before)
        phases[-1].update(shield=50, shieldAt=469, transferBlocked=469)
        run = dict(body, victory=True, phases=phases, maxHealth=total, round=4, start=1, end=715, kills=50,
                   deathTicks=240, ledger=True, achievement="defeat.dc-10", relic="crown", drops=1)
        row = dict(body, journey=run, roundAfter=4)
        cases.check_journey("K1", row, [screens, screens])
        for change in (dict(end=714), dict(ledger=False), dict(drops=2), dict(achievement=""), dict(kills=49)):
            with self.assertRaises(ValueError):
                cases.check_journey("K1", dict(row, journey=dict(run, **change)), [screens, screens])
        for change in (dict(uuid="other"), dict(serial=41), dict(age=5), dict(skill=2)):
            view = dict(screens, phase3={**screens["phase3"], **change})
            with self.assertRaises(ValueError):
                cases.check_journey("K1", row, [screens, view])
        for change in (dict(phase=4), dict(shiftTicks=59), dict(hpAfter=10), dict(castAt=250), dict(skill=11)):
            altered = phases[:]
            altered[2] = {**phases[2], **change}
            with self.assertRaises(ValueError):
                cases.check_journey("K1", dict(row, journey=dict(run, phases=altered)), [screens, screens])

    def test_brood_changes_on_phase_entry_and_the_refill_precedes_a_natural_chorus(self):
        body = dict(entity=42, uuid="hive")
        phases, screens = [], {}
        for n, skill in enumerate((1, 8, 7, 12), 1):
            before = cases.FULL["H"] * (5-n) / 4
            phases.append(dict(phase=n, skill=skill, serial=n, castAt=n*300, finishAt=n*300+181, hitAt=n*300+225,
                               hpBefore=before, hpAfter=before-25000, shiftTicks=60 if n < 4 else 0))
            screens[f"phase{n}"] = dict(body, skill=skill, serial=n, age=12, hp=before)
        phases[-1].update(chorusAt=1400, shield=48, shieldAt=1440, transferBlocked=1440, hitAt=1450)
        run = dict(body, victory=True, phases=phases, maxHealth=100000, round=2, start=1, end=1590, kills=81,
                   deathTicks=140, ledger=True, achievement="defeat.dc-08", relic="hive", drops=1)
        row = dict(body, journey=run, roundAfter=2)
        cases.check_journey("H2", row, [screens, screens])
        for change in (dict(shield=10), dict(shieldAt=1439), dict(chorusAt=1401), dict(transferBlocked=1439)):
            altered = phases[:-1] + [dict(phases[-1], **change)]
            with self.assertRaises(ValueError):
                cases.check_journey("H2", dict(row, journey=dict(run, phases=altered)), [screens, screens])
        phases[1]["skill"] = screens["phase2"]["skill"] = 1
        with self.assertRaises(ValueError):
            cases.check_journey("H2", row, [screens, screens])

    def test_rift_pulses_are_independent_but_crossings_do_not_stack(self):
        hits = [dict(actor="pilot", amount=144, age=t) for t in range(148, 185, 12)]
        hits += [dict(actor="pilot", amount=200, age=t) for t in range(200, 261, 12)]
        cases.check_damage("C10", dict(damage=hits))
        for invalid in (hits + [hits[-1]], [dict(hits[0], age=149)], [dict(hits[-1], age=272)]):
            with self.assertRaises(ValueError):
                cases.check_damage("C10", dict(damage=invalid))

    def test_hot_trough_strikes_once_before_three_burns(self):
        hits = [dict(actor="pilot", amount=28, age=42)]
        hits += [dict(actor="pilot", amount=4, age=t) for t in (62, 82, 102)]
        cases.check_damage("F7", dict(damage=hits))
        for bad in (hits[1:], hits + [dict(hits[0], age=42)], [dict(h, age=h["age"] - 1) for h in hits]):
            with self.assertRaises(ValueError):
                cases.check_damage("F7", dict(damage=bad))

    def test_heat_outlives_the_cast_on_each_client(self):
        hits = [dict(actor=who, amount=10, age=t) for who in ("pilot", "watch") for t in range(68, 209, 20)]
        cases.check_damage("C5", dict(damage=hits))
        for i in range(len(hits)):
            with self.assertRaises(ValueError):
                cases.check_damage("C5", dict(damage=hits[:i] + hits[i+1:]))

    def test_slow_level_must_survive_the_last_player_update(self):
        trace = {f"C13at{t}": dict(remaining=440-t if 40 <= t < 440 else 0, marks=0,
                                  level=2 if 40 <= t < 440 else 0)
                 for t in (39, 40, 77, 220, 439, 440, 441)}
        cases.check_mechanics("C13", trace)
        for tick in (39, 439, 440):
            with self.assertRaises(ValueError):
                cases.check_mechanics("C13", {**trace, "C13at"+str(tick): dict(remaining=0, marks=0, level=1)})

    def test_shell_centres_and_feet_have_distinct_heights(self):
        def point(height):
            return [100, 169, 200, 355, 170 + height, 340, 102, 169, 215]
        for name, expected in (("K3", 750), ("K11", 1110)):
            cases.check_mechanics(name, dict(centiblocks=[point(0), point(expected), point(0)]))
            for apex, end in ((expected - 60, 0), (expected, 90)):
                with self.assertRaises(ValueError):
                    cases.check_mechanics(name, dict(centiblocks=[point(0), point(apex), point(end)]))
