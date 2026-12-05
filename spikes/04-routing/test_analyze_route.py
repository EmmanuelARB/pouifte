"""Unit tests for analyze_route.py (stdlib unittest only)."""
import unittest

from analyze_route import (Route, Segment, analyze, cumulative_distances_m,
                           grade_samples, haversine_m, load, problem_stretches,
                           resampled_profile, segment_reasons)

FIXTURE = "fixtures/brouter-paris-short.geojson"
# Degrees of latitude per metre along a meridian (nominal, good to ~0.1 %).
M_PER_DEG_LAT = 111320.0


def meridian_route(profile, tags=None, start_lat=48.0):
    """Build a synthetic Route along a meridian from [(distance_m, elevation_m)]."""
    tags = tags or {}
    lat = start_lat
    points = [(0.0, lat, profile[0][1])]
    segments = []
    for (d0, _), (d1, ele) in zip(profile, profile[1:]):
        lat = start_lat + d1 / M_PER_DEG_LAT
        points.append((0.0, lat, ele))
        segments.append(Segment(distance_m=d1 - d0, tags=dict(tags),
                                end_lon=0.0, end_lat=lat))
    return Route(points=points, segments=segments,
                 declared_length_m=profile[-1][0], declared_ascent_m=0.0)


def flat_then_climb_profile(lead_m, climb_m, climb_gain_m, tail_m, base_ele=100.0):
    """Profile: flat lead, constant-grade climb, flat tail, points every 50 m."""
    profile = [(0, base_ele)]
    d = 0
    while d < lead_m:
        d = min(d + 50, lead_m)
        profile.append((d, base_ele))
    for i in range(1, int(climb_m / 50) + 1):
        profile.append((lead_m + i * 50, base_ele + climb_gain_m * i * 50 / climb_m))
    d = lead_m + climb_m
    while d < lead_m + climb_m + tail_m:
        d = min(d + 50, lead_m + climb_m + tail_m)
        profile.append((d, base_ele + climb_gain_m))
    return profile


class TestFixture(unittest.TestCase):
    """Checks against the real (read-only) BRouter fixture."""

    @classmethod
    def setUpClass(cls):
        cls.route = load(FIXTURE)
        cls.result = analyze(cls.route)

    def test_declared_length(self):
        self.assertEqual(self.route.declared_length_m, 3467)

    def test_geometric_length_within_3_percent(self):
        geo = cumulative_distances_m(self.route)[-1]
        self.assertLess(abs(geo - self.route.declared_length_m) / self.route.declared_length_m, 0.03)

    def test_first_segment_is_steps_at_start(self):
        steps = [s for s in self.result["problem_stretches"] if s["reason"] == "steps"]
        self.assertTrue(steps)
        self.assertAlmostEqual(steps[0]["start_km"], 0.0)
        self.assertEqual(self.route.segments[0].tags.get("highway"), "steps")

    def test_composition_contains_steps(self):
        highways = dict(self.result["composition_highway_km"])
        self.assertIn("steps", highways)
        self.assertGreater(highways["steps"], 0.0)


class TestHaversine(unittest.TestCase):
    def test_paris_to_berlin(self):
        d = haversine_m(2.3522, 48.8566, 13.4050, 52.5200)
        self.assertGreater(d, 877_000)
        self.assertLess(d, 880_000)


class TestSyntheticProfile(unittest.TestCase):
    def test_one_km_climb_of_100m(self):
        """1 km climb of +100 m: max grade ~10 %, ascent ~100 m."""
        route = meridian_route(flat_then_climb_profile(500, 1000, 100, 500))
        dists = cumulative_distances_m(route)
        _, ele = resampled_profile(route, dists)
        grades = grade_samples(ele)
        self.assertAlmostEqual(max(grades), 10.0, delta=0.5)
        ascent = sum(b - a for a, b in zip(ele, ele[1:]) if b > a)
        self.assertAlmostEqual(ascent, 100.0, delta=2.0)

    def test_400m_at_15_percent_is_one_steep_section(self):
        route = meridian_route(flat_then_climb_profile(500, 400, 60, 500))
        dists = cumulative_distances_m(route)
        _, ele = resampled_profile(route, dists)
        sections = [s for s in analyze(route)["steep_sections"]]
        self.assertEqual(len(sections), 1)
        self.assertGreater(sections[0]["max_grade_pct"], 14.0)


class TestMerging(unittest.TestCase):
    def test_three_consecutive_unpaved_segments_merge_into_one_stretch(self):
        route = meridian_route([(0, 100), (100, 100), (300, 100), (600, 100)],
                               tags={"highway": "track", "surface": "gravel"})
        starts = [0.0]
        for s in route.segments:
            starts.append(starts[-1] + s.distance_m)
        unpaved = [s for s in problem_stretches(route, starts) if s["reason"] == "unpaved"]
        self.assertEqual(len(unpaved), 1)
        self.assertAlmostEqual(unpaved[0]["length_m"], 600.0)


class TestReasons(unittest.TestCase):
    def test_classification(self):
        self.assertEqual(segment_reasons({"highway": "steps"}), ["steps"])
        self.assertEqual(segment_reasons({"highway": "cycleway", "bicycle": "no"}), ["not_cyclable"])
        self.assertEqual(segment_reasons({"highway": "path", "bicycle": "designated"}), [])
        self.assertEqual(segment_reasons({"highway": "footway"}), ["not_cyclable"])
        self.assertEqual(segment_reasons({"highway": "track"}), ["unpaved"])
        self.assertEqual(segment_reasons({"highway": "cycleway", "surface": "cobblestone"}), ["cobbles"])


class TestReasonRefinements(unittest.TestCase):
    def test_path_on_a_signed_bike_route_is_cyclable(self):
        self.assertNotIn("not_cyclable", segment_reasons({"highway": "path", "route_bicycle_rcn": "yes"}))
        self.assertIn("not_cyclable", segment_reasons({"highway": "path"}))

    def test_dismount_wins_over_bike_route(self):
        self.assertIn("not_cyclable",
                      segment_reasons({"highway": "path", "bicycle": "dismount", "route_bicycle_ncn": "yes"}))

    def test_grade1_track_without_surface_is_not_unpaved(self):
        self.assertNotIn("unpaved", segment_reasons({"highway": "track", "tracktype": "grade1"}))
        self.assertIn("unpaved", segment_reasons({"highway": "track", "tracktype": "grade3"}))


if __name__ == "__main__":
    unittest.main()
