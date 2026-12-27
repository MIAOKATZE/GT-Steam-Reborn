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

    def test_light_batches_are_counted_once_across_reload_and_the_compatibility_path(self):
        sample = {k: 0 for k in (*metrics.MATERIALS, *metrics.EXTRA_GL, *metrics.LIGHT)}
        track = [dict(sample, skill=7, cast=t, lightGL=g, lightAtlas=a, lightVertices=v)
                 for t, g, a, v in [(58, 120, 0, 480), (59, 121, 0, 548), (60, 0, 1, 44), (61, 0, 2, 52)]]
        self.assertEqual(metrics.material_counts(track, 60)["lightGL"], 1)
        self.assertEqual(metrics.light_counts(track, 60), dict(lightAtlas=2, lightVertices=120))
        track[-1]["lightVertices"] += 1
        with self.assertRaises(ValueError):
            metrics.light_counts(track, 60)
        del track[0]["lightAtlas"]
        with self.assertRaises(ValueError):
            metrics.material_counts(track, 60)

    def test_volume_batches_have_a_limit_and_survive_reload(self):
        empty = dict.fromkeys((*metrics.LIGHT, *metrics.VOLUME, "lightGL"), 0)
        frames = [dict(empty, skill=1, cast=t, volumeDraws=n, volumeSources=24*n, stillCaptures=c)
                  for t, n, c in [(4, 11, 1), (5, 12, 1), (6, 1, 1)]]
        stats = metrics.light_counts(frames, 6)
        self.assertEqual((stats["volumeDraws"], stats["volumeSources"], stats["stillCaptures"]), (2, 48, 1))
        for k, v in (("volumeDropped", 1), ("volumeSources", 25), ("volumeDraws", 0)):
            with self.assertRaises(ValueError):
                metrics.light_counts(frames[:-1] + [dict(frames[-1], **{k: v})], 6)
        del frames[0]["stillPasses"]
        with self.assertRaises(ValueError):
            metrics.light_counts(frames, 6)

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
        # A quiet casting slot after a summon is still part of the measured fight.
        track[-1]["skill"] = 0
        for i, r in enumerate(track):
            r.update(packetN=400 + 7 * i, **{c + x: (i if x == "N" else 10 * i)
                                         for c in metrics.NEARBY + metrics.SURROUNDING for x in "NB"})
        sample = metrics.client_times(track, boss, client)
        self.assertEqual(sample["incomingPackets"], 273)
        self.assertEqual(sample["frame"]["take"]["n"], sample["frame"]["action"]["n"] + 1)
        self.assertEqual(sample["traffic"]["velocity"], [0, 0])
        self.assertEqual(sample["traffic"]["nearVelocity"], [39, 390])
        track[-1]["corpseB"] += 1
        with self.assertRaisesRegex(ValueError, "subset"):
            metrics.client_times(track, boss, client)
        track[-1]["corpseB"] -= 1
        del track[0]["otherPayloadB"]
        with self.assertRaisesRegex(ValueError, "Incomplete traffic"):
            metrics.client_times(track, boss, client)
        track[0]["otherPayloadB"] = 0
        track[-1]["combatB"] = 0
        with self.assertRaises(ValueError):
            metrics.client_times(track, boss, client)
