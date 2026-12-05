#!/usr/bin/env python3
"""Turn a route polyline into a corridor polygon (band of W km on each side).

Method (standard library only):

1. Load a GeoJSON FeatureCollection, Feature, or bare LineString and drop
   any elevation component, keeping [lon, lat].
2. Simplify the line with Douglas-Peucker, implemented iteratively with an
   explicit stack (routes have tens of thousands of points). Distances are
   computed in a local equirectangular projection:
       x = R * dlon_rad * cos(lat0),  y = R * dlat_rad,  R = 6371008.8
   where lat0 is the latitude of the segment being tested (its midpoint),
   good enough at route scales (metre-level error for short segments).
3. Buffer: for each segment of the simplified line, emit one rectangle that
   extends W metres on each side of the segment AND W metres beyond both
   ends along the segment direction, so consecutive rectangles overlap at
   the joints and no gaps appear at bends. Corners are computed in the
   equirectangular projection centred on the segment midpoint and converted
   back to lon/lat. Each rectangle is a closed, counter-clockwise ring
   (RFC 7946 right-hand rule).
4. Output: a GeoJSON FeatureCollection with ONE Feature whose geometry is a
   MultiPolygon of all rectangles. Overlaps are intentional (no union is
   computed); `pmtiles extract --region` accepts overlapping polygons.
   Coordinates are rounded to 6 decimals.

Usage:
    python3 corridor.py ROUTE.geojson OUT.geojson [--width-km 5] [--tolerance-m 300]
"""

import argparse
import json
import math

EARTH_RADIUS_M = 6371008.8


def _to_local(lon, lat, lon0, lat0):
    """Equirectangular projection around (lon0, lat0): metres east/north."""
    x = math.radians(lon - lon0) * EARTH_RADIUS_M * math.cos(math.radians(lat0))
    y = math.radians(lat - lat0) * EARTH_RADIUS_M
    return x, y


def _to_lonlat(x, y, lon0, lat0):
    """Inverse of _to_local."""
    lat = lat0 + math.degrees(y / EARTH_RADIUS_M)
    lon = lon0 + math.degrees(x / (EARTH_RADIUS_M * math.cos(math.radians(lat0))))
    return lon, lat


def load_linestring(path):
    """Read a GeoJSON FeatureCollection, Feature, or bare LineString.

    Returns a list of [lon, lat] pairs (elevation, if present, is dropped).
    """
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    kind = data.get("type")
    if kind == "FeatureCollection":
        geometry = data["features"][0]["geometry"]
    elif kind == "Feature":
        geometry = data["geometry"]
    elif kind == "LineString":
        geometry = data
    else:
        raise ValueError("unsupported GeoJSON type: %r" % (kind,))
    if geometry.get("type") != "LineString":
        raise ValueError("expected a LineString geometry, got %r" % (geometry.get("type"),))
    return [[c[0], c[1]] for c in geometry["coordinates"]]


def _point_segment_distance(ax, ay, bx, by, px, py):
    """Distance from P to segment AB in a local flat projection (metres)."""
    dx, dy = bx - ax, by - ay
    length_sq = dx * dx + dy * dy
    if length_sq == 0.0:
        return math.hypot(px - ax, py - ay)
    t = ((px - ax) * dx + (py - ay) * dy) / length_sq
    t = max(0.0, min(1.0, t))
    return math.hypot(px - (ax + t * dx), py - (ay + t * dy))


def douglas_peucker(coords, tolerance_m):
    """Iterative Douglas-Peucker simplification with a tolerance in metres.

    Perpendicular distances are evaluated in an equirectangular projection
    whose reference latitude lat0 is the latitude of the segment being
    tested (the midpoint of the current chord). Uses an explicit stack so
    long inputs do not hit the recursion limit.
    """
    n = len(coords)
    if n <= 2:
        return [list(c[:2]) for c in coords]
    keep = [False] * n
    keep[0] = keep[-1] = True
    stack = [(0, n - 1)]
    while stack:
        i, j = stack.pop()
        if j <= i + 1:
            continue
        a, b = coords[i], coords[j]
        lat0 = (a[1] + b[1]) / 2.0  # latitude of the segment being tested
        ax, ay = _to_local(a[0], a[1], a[0], lat0)
        bx, by = _to_local(b[0], b[1], a[0], lat0)
        max_dist = -1.0
        max_index = -1
        for k in range(i + 1, j):
            px, py = _to_local(coords[k][0], coords[k][1], a[0], lat0)
            dist = _point_segment_distance(ax, ay, bx, by, px, py)
            if dist > max_dist:
                max_dist = dist
                max_index = k
        if max_dist > tolerance_m:
            keep[max_index] = True
            stack.append((i, max_index))
            stack.append((max_index, j))
    return [list(coords[k][:2]) for k in range(n) if keep[k]]


def segment_rectangles(coords, width_m):
    """One rectangle per segment: width_m on each side and past both ends.

    Returns closed counter-clockwise [lon, lat] rings rounded to 6 decimals.
    """
    rectangles = []
    for a, b in zip(coords, coords[1:]):
        lon0 = (a[0] + b[0]) / 2.0
        lat0 = (a[1] + b[1]) / 2.0
        ax, ay = _to_local(a[0], a[1], lon0, lat0)
        bx, by = _to_local(b[0], b[1], lon0, lat0)
        dx, dy = bx - ax, by - ay
        length = math.hypot(dx, dy)
        if length == 0.0:
            continue
        ux, uy = dx / length, dy / length
        nx, ny = -uy, ux  # left-hand normal
        sx, sy = ax - ux * width_m, ay - uy * width_m  # start pushed backwards
        ex, ey = bx + ux * width_m, by + uy * width_m  # end pushed forwards
        corners = [
            (sx - nx * width_m, sy - ny * width_m),  # start, right side
            (ex - nx * width_m, ey - ny * width_m),  # end, right side
            (ex + nx * width_m, ey + ny * width_m),  # end, left side
            (sx + nx * width_m, sy + ny * width_m),  # start, left side
        ]
        ring = [_to_lonlat(x, y, lon0, lat0) for x, y in corners]
        ring = [[round(lon, 6), round(lat, 6)] for lon, lat in ring]
        ring.append(list(ring[0]))  # closed ring (first point repeated last)
        rectangles.append(ring)
    return rectangles


def rectangle_area_km2(coords, width_m):
    """Approximate corridor area in km^2 (overlaps counted twice)."""
    total_m2 = 0.0
    for a, b in zip(coords, coords[1:]):
        lon0 = (a[0] + b[0]) / 2.0
        lat0 = (a[1] + b[1]) / 2.0
        ax, ay = _to_local(a[0], a[1], lon0, lat0)
        bx, by = _to_local(b[0], b[1], lon0, lat0)
        length = math.hypot(bx - ax, by - ay)
        total_m2 += (length + 2.0 * width_m) * (2.0 * width_m)
    return total_m2 / 1e6


def build_feature_collection(coords, simplified, width_m, tolerance_m):
    """Build the output FeatureCollection: one Feature, MultiPolygon geometry."""
    rectangles = segment_rectangles(simplified, width_m)
    properties = {
        "width_km": width_m / 1000.0,
        "tolerance_m": tolerance_m,
        "input_points": len(coords),
        "simplified_points": len(simplified),
        "rectangles": len(rectangles),
    }
    geometry = {
        "type": "MultiPolygon",
        "coordinates": [[ring] for ring in rectangles],
    }
    return {
        "type": "FeatureCollection",
        "features": [{"type": "Feature", "properties": properties, "geometry": geometry}],
    }


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Build a corridor MultiPolygon (GeoJSON) around a route polyline, "
        "for use as the --region of `pmtiles extract`."
    )
    parser.add_argument("route", help="input GeoJSON (FeatureCollection, Feature, or LineString)")
    parser.add_argument("out", help="output GeoJSON path")
    parser.add_argument("--width-km", type=float, default=5.0, help="corridor half-width in km (default 5)")
    parser.add_argument("--tolerance-m", type=float, default=300.0, help="Douglas-Peucker tolerance in m (default 300)")
    args = parser.parse_args(argv)

    coords = load_linestring(args.route)
    simplified = douglas_peucker(coords, args.tolerance_m)
    width_m = args.width_km * 1000.0
    feature_collection = build_feature_collection(coords, simplified, width_m, args.tolerance_m)
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(feature_collection, f)

    rectangles = feature_collection["features"][0]["geometry"]["coordinates"]
    area_km2 = rectangle_area_km2(simplified, width_m)
    print("input points: %d" % len(coords))
    print("simplified points: %d" % len(simplified))
    print("rectangles: %d" % len(rectangles))
    print(
        "approximate corridor area: %.1f km2 "
        "(sum of rectangle areas; rectangles overlap at joints, overlaps counted twice)"
        % area_km2
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
