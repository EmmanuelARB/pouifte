"""Unit tests for corridor.py (standard library only)."""

import json
import math
import os
import unittest

import corridor

HERE = os.path.dirname(os.path.abspath(__file__))
REAL_ROUTE = os.path.join(HERE, "..", "04-routing", "out", "ors-cycling-road.geojson")


def haversine_m(p, q):
    """Great-circle distance in metres between two [lon, lat] points."""
    lon1, lat1 = math.radians(p[0]), math.radians(p[1])
    lon2, lat2 = math.radians(q[0]), math.radians(q[1])
    dlat = lat2 - lat1
    dlon = lon2 - lon1
    a = math.sin(dlat / 2) ** 2 + math.cos(lat1) * math.cos(lat2) * math.sin(dlon / 2) ** 2
    return 2 * corridor.EARTH_RADIUS_M * math.asin(math.sqrt(a))


def point_in_ring(pt, ring):
    """Ray-casting point-in-polygon test; ring is a closed [lon, lat] ring."""
    x, y = pt[0], pt[1]
    inside = False
    for i in range(len(ring) - 1):  # skip the repeated closing vertex
        x1, y1 = ring[i][0], ring[i][1]
        x2, y2 = ring[i + 1][0], ring[i + 1][1]
        if (y1 > y) != (y2 > y):
            x_cross = x1 + (y - y1) * (x2 - x1) / (y2 - y1)
            if x < x_cross:
                inside = not inside
    return inside


def point_in_multipolygon(pt, polygons):
    return any(point_in_ring(pt, polygon[0]) for polygon in polygons)


def shoelace_area(ring):
    """Signed shoelace area of a lon/lat ring (positive = counter-clockwise)."""
    total = 0.0
    for i in range(len(ring) - 1):
        x1, y1 = ring[i][0], ring[i][1]
        x2, y2 = ring[i + 1][0], ring[i + 1][1]
        total += x1 * y2 - x2 * y1
    return total / 2.0


class TestDouglasPeucker(unittest.TestCase):
    def test_straight_line_collapses_to_endpoints(self):
        n = 1000
        coords = [[2.0 + (1.0 * i) / (n - 1), 50.0] for i in range(n)]
        simplified = corridor.douglas_peucker(coords, 300.0)
        self.assertEqual(len(simplified), 2)
        self.assertEqual(simplified[0], coords[0])
        self.assertEqual(simplified[-1], coords[-1])

    def test_l_shape_keeps_corner(self):
        coords = [[2.0, 50.0], [2.05, 50.0], [2.05, 50.05]]
        simplified = corridor.douglas_peucker(coords, 100.0)
        self.assertEqual(len(simplified), 3)
        self.assertEqual(simplified[1], [2.05, 50.0])

    def test_offset_point_kept_with_small_tolerance_dropped_with_large(self):
        dlat_deg = math.degrees(200.0 / corridor.EARTH_RADIUS_M)  # 200 m north
        coords = [[2.0, 50.0], [2.05, 50.0 + dlat_deg], [2.1, 50.0]]
        kept = corridor.douglas_peucker(coords, 100.0)
        self.assertEqual(len(kept), 3)
        self.assertEqual(kept[1], [2.05, 50.0 + dlat_deg])
        dropped = corridor.douglas_peucker(coords, 300.0)
        self.assertEqual(len(dropped), 2)


class TestRectangle(unittest.TestCase):
    def make_east_segment(self):
        """10 km east-west segment at latitude 50 degrees."""
        lat = 50.0
        dlon_deg = math.degrees(10000.0 / (corridor.EARTH_RADIUS_M * math.cos(math.radians(lat))))
        return [[2.0, lat], [2.0 + dlon_deg, lat]]

    def test_rectangle_geometry(self):
        coords = self.make_east_segment()
        width_m = 5000.0
        rectangles = corridor.segment_rectangles(coords, width_m)
        self.assertEqual(len(rectangles), 1)
        ring = rectangles[0]

        # closed ring: first point repeated last
        self.assertEqual(len(ring), 5)
        self.assertEqual(ring[0], ring[-1])

        # counter-clockwise: positive shoelace area in lon/lat
        self.assertGreater(shoelace_area(ring), 0.0)

        # north edge is W (5 km, +/-1%) north of the segment (haversine)
        north_lat = max(p[1] for p in ring)
        north_points = [p for p in ring if p[1] == north_lat]
        north_mid = [sum(p[0] for p in north_points) / len(north_points), north_lat]
        segment_mid = [(coords[0][0] + coords[1][0]) / 2.0, coords[0][1]]
        self.assertAlmostEqual(haversine_m(north_mid, segment_mid), width_m, delta=width_m * 0.01)

        # east edge is W (5 km, +/-1%) beyond the segment end (haversine)
        east_lon = max(p[0] for p in ring)
        east_points = [p for p in ring if p[0] == east_lon]
        east_mid = [east_lon, sum(p[1] for p in east_points) / len(east_points)]
        self.assertAlmostEqual(haversine_m(east_mid, coords[1]), width_m, delta=width_m * 0.01)


class TestCoverage(unittest.TestCase):
    def test_zigzag_route_fully_covered(self):
        """Every point of a synthetic zig-zag route lies inside some rectangle."""
        coords = []
        n = 20
        for i in range(n + 1):
            lon = 2.0 + 0.2 * i / n
            lat = 50.0 + (0.01 if i % 2 else 0.0)  # ~1.1 km vertical zig-zag
            coords.append([lon, lat])
        width_m = 500.0
        simplified = corridor.douglas_peucker(coords, 1.0)
        feature_collection = corridor.build_feature_collection(coords, simplified, width_m, 1.0)
        polygons = feature_collection["features"][0]["geometry"]["coordinates"]
        self.assertEqual(feature_collection["features"][0]["geometry"]["type"], "MultiPolygon")
        for point in coords:
            self.assertTrue(
                point_in_multipolygon(point, polygons),
                "route point %r not covered by any rectangle" % (point,),
            )


class TestRealRoute(unittest.TestCase):
    @unittest.skipUnless(os.path.exists(REAL_ROUTE), "real route file not available")
    def test_real_route_corridor(self):
        coords = corridor.load_linestring(REAL_ROUTE)
        simplified = corridor.douglas_peucker(coords, 300.0)
        feature_collection = corridor.build_feature_collection(coords, simplified, 5000.0, 300.0)
        feature = feature_collection["features"][0]
        geometry = feature["geometry"]
        self.assertEqual(geometry["type"], "MultiPolygon")
        self.assertGreaterEqual(len(geometry["coordinates"]), 1)
        self.assertLess(len(simplified), len(coords) / 5)
        rings = [polygon[0] for polygon in geometry["coordinates"]]
        for i in range(0, len(coords), 50):
            self.assertTrue(
                point_in_multipolygon(coords[i], geometry["coordinates"]),
                "input point %d (%r) not inside the corridor" % (i, coords[i]),
            )


if __name__ == "__main__":
    unittest.main()
