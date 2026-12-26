# SPDX-License-Identifier: AGPL-3.0-only
# Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

import unittest

from tools.testlab.passage import verdict


def trial():
    rows = []

    def add(tick, event, marks=0, age=0, phase=4):
        hp = 999000 if phase == 1 else 249750
        rows.append(dict(tick=str(tick), event=event, sentences=str(marks),
                         cast=str(age), phase=str(phase), skill="11", hp=str(hp), max="999000"))

    add(100, "ready-4")
    add(1301, "stasis-due")
    start = 1320
    for index in range(10):
        add(start, "stasis-cast", index)
        for t in range(168):
            if t == 48:
                add(start + t, "stasis-lock", index, t)
            if t == 108:
                if index == 9:
                    add(start + t, "gtsr.verdict")
                    add(start + t, "verdict")
                    break
                add(start + t, "stasis-ready", index + 1, t)
            add(start + t, "-", index + int(t >= 108), t)
        start += 168
    for t, label in enumerate(("new-player", "respawn", "resumed")):
        add(start + t, label, phase=1)
    for phase in range(1, 5):
        add(start + phase * 100, f"retry-cast-{phase}", phase=phase)
    return rows


class PassageVerdictTest(unittest.TestCase):
    def verify(self, rows):
        issues, result = [], {}
        verdict(rows, result, lambda ok, reason: None if ok else issues.append(reason))
        return issues, result

    def test_full_wait_and_nine_readiness_shortcuts(self):
        issues, result = self.verify(trial())
        self.assertFalse(issues)
        self.assertEqual(result, dict(firstCooldownTicks=1200, waitForFreeCast=19, stasisCasts=10,
                                      acceleratedWaits=9, beforeVerdict=9))

    def test_missing_edges_fail_independently(self):
        for event in ("ready-4", "stasis-due", "stasis-cast", "stasis-lock", "stasis-ready", "gtsr.verdict",
                      "verdict", "new-player", "respawn", "resumed", "retry-cast-4", "-"):
            with self.subTest(event=event):
                rows = trial()
                rows.remove(next(r for r in rows if r["event"] == event))
                self.assertTrue(self.verify(rows)[0])

    def test_early_hit_legacy_limit_and_failed_reset(self):
        for event, field, value in (("stasis-due", "tick", "1300"), ("-", "sentences", "1"),
                                    ("-", "cast", "5"), ("-", "skill", "8"), ("verdict", "sentences", "14"),
                                    ("verdict", "tick", "2939"), ("respawn", "hp", "249750"),
                                    ("resumed", "phase", "4")):
            with self.subTest(event=event, field=field):
                rows = trial()
                next(r for r in rows if r["event"] == event)[field] = value
                self.assertTrue(self.verify(rows)[0])
