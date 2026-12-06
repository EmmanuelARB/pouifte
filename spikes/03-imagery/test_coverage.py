#!/usr/bin/env python3
"""Offline unit tests for coverage.py (no network, fixtures + fakes only)."""

import io
import json
import math
import os
import sys
import tempfile
import time
import unittest
from contextlib import redirect_stdout
from unittest import mock

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import coverage

HERE = os.path.dirname(os.path.abspath(__file__))
ROUTE = os.path.join(HERE, "..", "04-routing", "out", "ors-cycling-road.geojson")

FAKE_TOKEN = "FAKE_TOKEN_never_print_123"


def load_fixture(name):
    with open(os.path.join(HERE, "fixtures", name), "r", encoding="utf-8") as fh:
        return json.load(fh)


def meridian_line(length_m, step_m=500.0, lat0=45.0, lon0=2.0):
    """North-south LineString coords [lon, lat, ele], lat0 -> north."""
    lat_per_m = 180.0 / (math.pi * 6371008.8)  # degrees of latitude per metre
    coords = []
    n = int(length_m // step_m)  # floor: total length <= length_m
    for i in range(n + 1):
        coords.append([lon0, lat0 + i * step_m * lat_per_m, 100.0])
    return coords


def write_route(path, coords):
    with open(path, "w", encoding="utf-8") as fh:
        json.dump({"type": "FeatureCollection",
                   "features": [{"type": "Feature",
                                 "geometry": {"type": "LineString",
                                              "coordinates": coords}}]}, fh)


def write_token_file(path):
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("# secrets\nother.key=ignored\n"
                 f"mapillary.token={FAKE_TOKEN}\n")


class TestSamplePoints(unittest.TestCase):
    def test_straight_10_5km_north_south(self):
        """11 samples km 0..10, 1000 m +/- 1 m apart, heading matches direction."""
        coords = meridian_line(10_500.0)  # south -> north, 22 vertices
        samples = coverage.sample_points(coords, step_m=1000.0)
        self.assertEqual(len(samples), 11)
        self.assertEqual([s["km"] for s in samples], list(range(11)))
        for a, b in zip(samples, samples[1:]):
            d = coverage.haversine(a["lon"], a["lat"], b["lon"], b["lat"])
            self.assertAlmostEqual(d, 1000.0, delta=1.0)
        # line goes north, so heading ~ 0 (including the end sample)
        for s in samples:
            self.assertLess(min(s["heading"], 360.0 - s["heading"]), 1.0,
                            msg=f"heading {s['heading']} at km {s['km']}")

    def test_real_route_smoke(self):
        with open(ROUTE, "r", encoding="utf-8") as fh:
            route = json.load(fh)
        coords = route["features"][0]["geometry"]["coordinates"]
        samples = coverage.sample_points(coords, step_m=1000.0)
        total = sum(coverage.haversine(coords[i - 1][0], coords[i - 1][1],
                                       coords[i][0], coords[i][1])
                    for i in range(1, len(coords)))
        # one sample per km from km 0 to the last km within the route
        self.assertEqual(len(samples), int(total // 1000.0) + 1)
        self.assertGreater(total / 1000.0, 1080.0)  # ~1087 km route
        self.assertTrue(all(math.isfinite(s["heading"]) for s in samples))


class TestAngleDiff(unittest.TestCase):
    def test_examples(self):
        self.assertEqual(coverage.angle_diff(350, 10), 20)
        self.assertEqual(coverage.angle_diff(90, 270), 180)
        self.assertEqual(coverage.angle_diff(10, 350), 20)
        self.assertEqual(coverage.angle_diff(45, 45), 0)


class TestClassify(unittest.TestCase):
    def setUp(self):
        self.now_ms = time.time() * 1000.0
        self.field = load_fixture("radius-field.json")["data"]
        self.paris = load_fixture("radius-paris.json")["data"]

    def test_field_heading_100_is_forward(self):
        # Fixture check: all 5 images are non-pano, computed_compass_angle
        # spans 69.8..108.8 (camera facing ~100 deg), so with heading 100
        # every angle_diff is <= 45 and the expected kind is "forward".
        for img in self.field:
            self.assertFalse(img["is_pano"])
            self.assertLessEqual(
                coverage.angle_diff(img["computed_compass_angle"], 100.0), 45.0)
        res = coverage.classify(self.field, 100.0, self.now_ms,
                                lat=50.51088, lon=7.33320)
        self.assertTrue(res["found"])
        self.assertEqual(res["kind"], "forward")
        self.assertEqual(res["id"], "1945989429908741")  # best quality 0.734
        self.assertIsInstance(res["age_years"], float)
        self.assertIsInstance(res["distance_m"], float)

    def test_field_heading_280_is_wrong_direction(self):
        # Same fixture, rider heading 280 (opposite direction): all images
        # face ~100 deg, none is a pano, so the only options are
        # "wrong_direction" images (angle_diff >= 135 > 45 for all of them).
        for img in self.field:
            self.assertGreater(
                coverage.angle_diff(img["computed_compass_angle"], 280.0), 45.0)
        res = coverage.classify(self.field, 280.0, self.now_ms,
                                lat=50.51088, lon=7.33320)
        self.assertTrue(res["found"])
        self.assertEqual(res["kind"], "wrong_direction")

    def test_paris_pano_is_coherent(self):
        # All 5 Paris images are panos (is_pano true): a 360 image can always
        # face the riding direction, so kind must be "pano" at any heading.
        for img in self.paris:
            self.assertTrue(img["is_pano"])
        res = coverage.classify(self.paris, 100.0, self.now_ms,
                                lat=48.8570, lon=2.3521)
        print("paris classify result:", json.dumps(res, sort_keys=True))
        self.assertTrue(res["found"])
        self.assertEqual(res["kind"], "pano")
        self.assertEqual(res["id"], "4434324453546511")  # best quality 0.943
        self.assertLess(res["distance_m"], 50.0)

    def test_empty_data_is_none(self):
        res = coverage.classify([], 100.0, self.now_ms)
        self.assertFalse(res["found"])
        self.assertEqual(res["kind"], "none")
        self.assertIsNone(res["id"])


class TestResume(unittest.TestCase):
    def test_resume_no_duplicates(self):
        """Interrupt main after 2 samples, rerun: one line per km, no dupes."""
        # ~3 km synthetic route (2900 m nominal -> 2500 m actual, so km
        # indexes are deterministically 0..2)
        coords = meridian_line(2_900.0, step_m=500.0)
        self.assertLess(coverage.haversine(coords[0][0], coords[0][1],
                                           coords[-1][0], coords[-1][1]), 3_000.0)
        with tempfile.TemporaryDirectory() as tmp:
            route_path = os.path.join(tmp, "route.geojson")
            out_path = os.path.join(tmp, "out.jsonl")
            token_path = os.path.join(tmp, "secrets.properties")
            write_route(route_path, coords)
            write_token_file(token_path)

            calls = {"n": 0}

            def fake_fetch(lat, lon, token):
                calls["n"] += 1
                if calls["n"] > 2:
                    raise RuntimeError("simulated interruption")
                return {"data": load_fixture("radius-field.json")["data"][:1]}

            with mock.patch.object(coverage, "fetch", side_effect=fake_fetch), \
                    mock.patch.object(coverage.time, "sleep"), \
                    redirect_stdout(io.StringIO()) as stdout, \
                    redirect_stderr_to(io.StringIO()):
                with self.assertRaises(RuntimeError):
                    coverage.main([route_path, out_path,
                                   "--token-file", token_path])
            with open(out_path, "r", encoding="utf-8") as fh:
                lines1 = fh.readlines()
            self.assertEqual(len(lines1), 2)
            self.assertEqual([json.loads(l)["km"] for l in lines1], [0, 1])

            # second run: fetch works, resumes after km 1
            def ok_fetch(lat, lon, token):
                self.assertEqual(token, FAKE_TOKEN)
                return {"data": load_fixture("radius-paris.json")["data"][:1]}

            with mock.patch.object(coverage, "fetch", side_effect=ok_fetch), \
                    mock.patch.object(coverage.time, "sleep"), \
                    redirect_stdout(io.StringIO()) as stdout2, \
                    redirect_stderr_to(io.StringIO()):
                coverage.main([route_path, out_path,
                               "--token-file", token_path])
            with open(out_path, "r", encoding="utf-8") as fh:
                kms = [json.loads(l)["km"] for l in fh]
            self.assertEqual(kms, [0, 1, 2])
            self.assertEqual(len(kms), len(set(kms)))

            # the token never leaked to stdout or to the output file
            self.assertNotIn(FAKE_TOKEN, stdout2.getvalue())
            with open(out_path, "r", encoding="utf-8") as fh:
                self.assertNotIn(FAKE_TOKEN, fh.read())
            self.assertNotIn(FAKE_TOKEN, stdout.getvalue())


class redirect_stderr_to:
    """Minimal context manager replacing sys.stderr (main logs to stderr)."""

    def __init__(self, buf):
        self.buf = buf

    def __enter__(self):
        self.old = sys.stderr
        sys.stderr = self.buf
        return self.buf

    def __exit__(self, *exc):
        sys.stderr = self.old
        return False


class TestReport(unittest.TestCase):
    def _records(self):
        recs = []
        kinds = ["forward", "pano", "none", "none", "none", "none",
                 "forward", "none", "none", "none"]
        for km, kind in enumerate(kinds):
            recs.append({"km": km, "kind": kind,
                         "found": kind != "none",
                         "age_years": 2.0 if kind != "none" else None,
                         "distance_m": 10.0 + km if kind != "none" else None})
        return recs

    def test_longest_gaps(self):
        gaps = coverage.longest_gaps(self._records())
        # usable at km 0, 1, 6 -> gaps (2,4) and (7,3)
        self.assertEqual(gaps[0], (2, 4))
        self.assertEqual(gaps[1], (7, 3))

    def test_longest_gaps_with_missing_km(self):
        # a km with no line at all counts as unusable
        recs = [{"km": 0, "kind": "forward"}, {"km": 4, "kind": "pano"}]
        self.assertEqual(coverage.longest_gaps(recs)[0], (1, 3))

    def test_summarize_markdown(self):
        buf = io.StringIO()
        with redirect_stdout(buf):
            pass
        text = coverage.summarize(self._records())
        self.assertIn("samples: 10", text)
        self.assertIn("usable (forward or pano): 30.0%", text)
        self.assertIn("| 2 | 4 |", text)
        self.assertIn("| 7 | 3 |", text)


class TestToken(unittest.TestCase):
    def test_read_token(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "s.properties")
            write_token_file(path)
            self.assertEqual(coverage.read_token(path), FAKE_TOKEN)

    def test_read_token_missing_line(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = os.path.join(tmp, "s.properties")
            with open(path, "w", encoding="utf-8") as fh:
                fh.write("other=1\n")
            with self.assertRaises(ValueError):
                coverage.read_token(path)


if __name__ == "__main__":
    unittest.main()
