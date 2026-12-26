"""Synthetic evidence only. Exercise tick boundaries, interpolation gaps and cumulative counters."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import technique_metrics as metrics


class TechniqueMetricsTest(unittest.TestCase):
    def test_cold_chunk_spike_keeps_its_actual_cast_tick(self):
        row = dict(tickMicros=[80000, 8000, 7000, 6000, 50000, 70000, 1000], firstSampleAge=-4, end=2,
                   chunkChanges=[[0, 100], [3, 106], [5, 115], [6, 109]])
        times = metrics.server_times(row)
        self.assertEqual(times["peakAge"], 1)
        self.assertEqual(times["overBudget"], [[1, 70, 9]])
        self.assertEqual(times["action"]["p100"], 70)
        row["chunkChanges"].append([6, 110])
        with self.assertRaises(ValueError):
            metrics.server_times(row)

    def test_shader_reload_only_restarts_the_program_counters(self):
        track = [dict(skill=10, cast=t, stoneGL=n, watchN=n)
                 for t, n in [(152, 458), (153, 460), (154, 1), (154, 2), (155, 3)]]
        self.assertEqual(metrics.counter_delta(track, "stoneGL", 154), 5)
        for name, when in (("watchN", 154), ("stoneGL", None), ("stoneGL", 155)):
            with self.assertRaises(ValueError):
                metrics.counter_delta(track, name, when)

    def test_tick_zero_belongs_to_action(self):
        row = dict(tickMicros=[12000] * 5 + [2200] * 40 + [15000, 1100], firstSampleAge=-45, end=1)
        times = metrics.server_times(row)
        self.assertEqual(times["idle"]["n"], 40)
        self.assertEqual(times["idle"]["p100"], 2.2)
        self.assertEqual(times["action"]["p100"], 15)
        row["tickMicros"].pop()
        with self.assertRaises(ValueError):
            metrics.server_times(row)

    def test_intervals_and_payloads(self):
        boss = dict(key="K3", uuid="boss", serial=2, skill=8, entity=39)
        client = dict(boss, readback=False)
        track = []
        for n in range(40):
            track.append(dict(ms=n * 50, frameNs=(n + 1) * 1000000, renderNs=200000, readNs=0,
                              dropped=0, culled=0, draws=1, vertices=16, tiles=4, boss=39,
                              skill=0 if n < 20 else 8, **{k: 10 for k in metrics.MATERIALS},
                              **{c + x: 300 + n * (1 if x == "N" else 90)
                                 for c in metrics.CHANNELS for x in "NB"}))
        result = metrics.client_times(track, boss, client)
        self.assertEqual(result["traffic"]["combat"], [39, 3510])
        self.assertNotIn("velocity", result["traffic"])
        for i, row in enumerate(track):
            row.update(positionN=i + 4, positionB=(i + 4) * 33, velocityN=7, velocityB=70)
        traffic = metrics.client_times(track, boss, client)["traffic"]
        self.assertEqual(traffic["position"], [39, 1287])
        self.assertEqual(traffic["velocity"], [0, 0])
        self.assertEqual(traffic["combat"], result["traffic"]["combat"])
        del track[0]["velocityB"]
        with self.assertRaisesRegex(ValueError, "Incomplete player motion"):
            metrics.client_times(track, boss, client)
        track[0]["velocityB"] = 70
        self.assertEqual(result["frame"]["action"]["p95"], 39)
        self.assertEqual(result["render"]["idle"]["p50"], 0.2)
        self.assertIsNone(result["read"])
        for wrong in (dict(client, serial=1), dict(client, readback=True), dict(client, uuid="other")):
            with self.assertRaises(ValueError):
                metrics.client_times(track, boss, wrong)
        track[-1]["combatB"] = 0
        with self.assertRaises(ValueError):
            metrics.client_times(track, boss, client)
