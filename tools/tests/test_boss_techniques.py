"""The replay is an independent carrier of the server-side timing fixture."""
import csv
import json
from pathlib import Path
import tempfile
import unittest

from tools import extract_boss_techniques as book


class BossTechniqueTests(unittest.TestCase):
    def setUp(self):
        self.moves = book.read_book(book.GOLDEN)

    def test_replay_round_trip_only_discards_presentation_fields(self):
        book.validate(self.moves)
        for key, move in self.moves.items():
            move.update(key=key, k=key[0], role="attack", tip="step aside", eye=move["events"][0]["t"])
        with tempfile.TemporaryDirectory() as folder:
            index = Path(folder) / "index.js"
            index.write_text("window.GTSR_INDEX=" + json.dumps({"skills": self.moves}) + ";", encoding="utf-8")
            decoded = book.read_book(index)
            self.assertEqual(book.encode(decoded), book.GOLDEN.read_text(encoding="utf-8"))
            self.moves["K7"]["key"] = "K6"
            index.write_text("window.GTSR_INDEX=" + json.dumps({"skills": self.moves}) + ";", encoding="utf-8")
            with self.assertRaises(ValueError):
                book.read_book(index)

    def test_rift_exports_only_hit_ticks_while_the_whip_moves_every_tick(self):
        with tempfile.TemporaryDirectory() as folder:
            book.write_axis(self.moves, Path(folder))
            with (Path(folder) / "expected.csv").open(encoding="utf-8", newline="") as stream:
                samples = {(r["key"], int(r["tick"])) for r in csv.DictReader(stream)}
        self.assertEqual({t for k, t in samples if k == "C10"}, {84, *range(148, 185, 12), *range(200, 261, 12)})
        self.assertEqual({t for k, t in samples if k == "F9"}, {72, *range(88, 119)})
        self.moves["C10"]["events"][-1]["b"] -= 1
        with self.assertRaises(ValueError):
            book.validate(self.moves)
