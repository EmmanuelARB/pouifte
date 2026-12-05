#!/usr/bin/env python3
"""Analyzer for BRouter GeoJSON routes: is a long route rideable on a home trainer?

BRouter elevation data comes from SRTM, which is noisy at the scale of a single
track point (a few metres of error per point).  Point-to-point grades would
therefore be meaningless, so the profile is resampled every 50 m and the grade
is measured over a sliding 200 m window: 50 m is fine enough to catch short
ramps, and 200 m averages out the noise while still isolating a steep pitch.

Standard library only.  Usage:
    python3 analyze_route.py ROUTE.geojson [--json OUT.json]
"""
import argparse
import json
import math
from bisect import bisect_right
from dataclasses import dataclass
from itertools import accumulate

EARTH_RADIUS_M = 6371008.8
RESAMPLE_STEP_M = 50.0     # elevation resampling step
GRADE_WINDOW_M = 200.0     # sliding window used to smooth the grade
STEEP_GRADE_PCT = 12.0     # uphill grade above which a stretch is "steep"
STEEP_MIN_LENGTH_M = 200.0
PROBLEM_SURFACE_UNPAVED = {"unpaved", "gravel", "fine_gravel", "compacted", "dirt",
                           "earth", "ground", "grass", "sand", "mud", "pebblestone", "rock"}
PROBLEM_SURFACE_COBBLES = {"sett", "cobblestone", "unhewn_cobblestone", "paving_stones"}
NOT_CYCLABLE_HIGHWAY = {"footway", "pedestrian", "path"}
BICYCLE_OK = {"yes", "designated", "permissive"}


@dataclass
class Segment:
    """One BRouter way segment: ends at (end_lon, end_lat), spans distance_m."""
    distance_m: float
    tags: dict
    end_lon: float
    end_lat: float


@dataclass
class Route:
    """A parsed route: track points (lon, lat, ele_m) and way segments."""
    points: list  # [(lon, lat, ele_m_or_None)]
    segments: list  # [Segment]
    declared_length_m: float
    declared_ascent_m: float


def haversine_m(lon1, lat1, lon2, lat2):
    """Great-circle distance in metres on a sphere of radius EARTH_RADIUS_M."""
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = p2 - p1
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * EARTH_RADIUS_M * math.asin(math.sqrt(a))


def _fill_elevations(points):
    """Fill missing elevations by linear interpolation between known neighbours.

    Points before the first or after the last known value get that nearest value.
    Single linear pass with two pointers, so it scales to long routes.
    """
    n = len(points)
    out = [p[2] for p in points]
    prev = next((i for i in range(n) if out[i] is not None), None)
    while prev is not None and prev < n:
        nxt = next((i for i in range(prev + 1, n) if out[i] is not None), None)
        if nxt is None:
            for i in range(prev + 1, n):
                out[i] = out[prev]
            break
        for i in range(prev + 1, nxt):
            t = (i - prev) / (nxt - prev)
            out[i] = out[prev] + t * (out[nxt] - out[prev])
        prev = nxt
    return out


def load(path):
    """Load a BRouter GeoJSON FeatureCollection into a Route."""
    with open(path, "r", encoding="utf-8") as f:
        data = json.load(f)
    feature = data["features"][0]
    missing = [(c[0], c[1], c[2] if len(c) > 2 else None) for c in feature["geometry"]["coordinates"]]
    raw_points = [(lon, lat, ele) for (lon, lat, _), ele in zip(missing, _fill_elevations(missing))]

    header = feature["properties"]["messages"][0]
    col = {name: i for i, name in enumerate(header)}
    segments = []
    for row in feature["properties"]["messages"][1:]:
        tags = dict(t.split("=", 1) for t in row[col["WayTags"]].split() if "=" in t)
        segments.append(Segment(distance_m=float(row[col["Distance"]]), tags=tags,
                                end_lon=int(row[col["Longitude"]]) / 1e6,
                                end_lat=int(row[col["Latitude"]]) / 1e6))
    return Route(points=raw_points, segments=segments,
                 declared_length_m=float(feature["properties"]["track-length"]),
                 declared_ascent_m=float(feature["properties"].get("filtered ascend", "0")))


def cumulative_distances_m(route):
    """Cumulative geometric distance at each track point."""
    dists = [0.0]
    for (lon1, lat1, _), (lon2, lat2, _) in zip(route.points, route.points[1:]):
        dists.append(dists[-1] + haversine_m(lon1, lat1, lon2, lat2))
    return dists


def resampled_profile(route, dists):
    """Elevation every RESAMPLE_STEP_M by linear interpolation of the profile.

    Returns (positions_m, elevations_m).  Positions are exact multiples of the
    step; a trailing partial step shorter than the step is ignored (the grade
    windows below need full 200 m spans anyway).
    """
    total = dists[-1]
    positions, elevations = [], []
    i = 0
    pos = 0.0
    while pos <= total + 1e-9:
        while i < len(dists) - 2 and dists[i + 1] < pos:
            i += 1
        span = dists[i + 1] - dists[i]
        t = 0.0 if span <= 0 else (pos - dists[i]) / span
        elevations.append(route.points[i][2] + t * (route.points[i + 1][2] - route.points[i][2]))
        positions.append(pos)
        pos += RESAMPLE_STEP_M
    return positions, elevations


def grade_samples(elevations):
    """Grade (%) at each 50 m step over a sliding 200 m window.

    Sample k sits at km k*50/1000 and compares elevation at k and k+4 steps:
    grade = 100 * (ele[k+4] - ele[k]) / 200.  Only full windows are emitted.
    """
    n_steps = int(GRADE_WINDOW_M / RESAMPLE_STEP_M)  # 4 steps of 50 m = 200 m
    return [100.0 * (elevations[k + n_steps] - elevations[k]) / GRADE_WINDOW_M
            for k in range(len(elevations) - n_steps)]


GRADE_BIN_LABELS = ["< -12 %", "-12..-8 %", "-8..-4 %", "-4..0 %",
                    "0..4 %", "4..8 %", "8..12 %", "> 12 %"]


def _grade_bin(grade):
    """Label of the left-closed grade bin the value falls into."""
    return GRADE_BIN_LABELS[bisect_right((-12, -8, -4, 0, 4, 8, 12), grade)]


def grade_histogram_km(grades):
    """Kilometres per grade bin (each 50 m step carries its window's grade)."""
    hist = {label: 0.0 for label in GRADE_BIN_LABELS}  # plain dict keeps insertion order (Py 3.7+)
    for g in grades:
        hist[_grade_bin(g)] += RESAMPLE_STEP_M / 1000.0
    return hist


def steep_sections(grades):
    """Contiguous uphill stretches steeper than 12 % for at least 200 m."""
    sections = []
    run = []
    for k, g in enumerate(grades + [float("-inf")]):  # sentinel flushes the last run
        if g > STEEP_GRADE_PCT:
            run.append(k)
            continue
        if len(run) * RESAMPLE_STEP_M >= STEEP_MIN_LENGTH_M:
            sections.append({"start_km": run[0] * RESAMPLE_STEP_M / 1000.0,
                             "length_m": len(run) * RESAMPLE_STEP_M,
                             "max_grade_pct": round(max(grades[k] for k in run), 1)})
        run = []
    return sections


def segment_reasons(tags):
    """Classify one way segment; returns the list of problem reasons (may be empty)."""
    reasons = []
    highway = tags.get("highway")
    surface = tags.get("surface")
    bicycle = tags.get("bicycle")
    if highway == "steps":
        reasons.append("steps")
    # BRouter adds route_bicycle_{icn,ncn,rcn,lcn}=yes when the way belongs to a cycle route
    # relation: such paths/footways are signed bike routes (very common in Germany).
    on_bike_route = any(k.startswith("route_bicycle_") for k in tags)
    if bicycle in {"no", "dismount"} or (
        highway in NOT_CYCLABLE_HIGHWAY and bicycle not in BICYCLE_OK and not on_bike_route
    ):
        reasons.append("not_cyclable")
    # tracktype=grade1 means a solid, usually paved, track.
    untagged_track = highway == "track" and surface is None and tags.get("tracktype") != "grade1"
    if surface in PROBLEM_SURFACE_UNPAVED or untagged_track:
        reasons.append("unpaved")
    if surface in PROBLEM_SURFACE_COBBLES:
        reasons.append("cobbles")
    return reasons


def _merge_consecutive(flags):
    """Merge runs of consecutive flagged segment indices into (start, end_exclusive)."""
    runs, start = [], None
    for i in range(len(flags) + 1):
        if i < len(flags) and flags[i]:
            if start is None:
                start = i
        elif start is not None:
            runs.append((start, i))
            start = None
    return runs


def problem_stretches(route, seg_starts_km):
    """Per reason: merged stretches of consecutive flagged segments, longest first.

    Each stretch reports its start km (cumulative route distance at the first
    segment), its total length, the combined tags of its segments, and the end
    lat/lon of the last segment of the stretch.
    """
    per_segment = [segment_reasons(s.tags) for s in route.segments]
    stretches = []
    for reason in ("steps", "not_cyclable", "unpaved", "cobbles"):
        flags = [reason in rs for rs in per_segment]
        for start, end in _merge_consecutive(flags):
            segs = route.segments[start:end]
            stretches.append({"reason": reason,
                              "start_km": round(seg_starts_km[start] / 1000.0, 3),
                              "length_m": round(sum(s.distance_m for s in segs), 1),
                              "tags": {k: v for s in segs for k, v in s.tags.items()},
                              "end_lat": segs[-1].end_lat,
                              "end_lon": segs[-1].end_lon})
    stretches.sort(key=lambda s: (-s["length_m"], s["reason"]))
    return stretches


def composition_km(route):
    """Kilometres per highway value and per surface value ('unknown' when absent)."""
    high, surf = {}, {}

    def add(counter, key, km):
        counter[key] = counter.get(key, 0.0) + km

    for s in route.segments:
        km = s.distance_m / 1000.0
        add(high, s.tags.get("highway", "unknown"), km)
        add(surf, s.tags.get("surface", "unknown"), km)
    return sorted(high.items(), key=lambda kv: -kv[1]), sorted(surf.items(), key=lambda kv: -kv[1])


def analyze(route):
    """Full analysis of a Route as a plain dict (also the JSON payload)."""
    dists = cumulative_distances_m(route)
    geometric_m = dists[-1]
    rel_diff = (geometric_m - route.declared_length_m) / route.declared_length_m if route.declared_length_m else 0.0
    _, ele = resampled_profile(route, dists)
    grades = grade_samples(ele)
    ascent = sum(b - a for a, b in zip(ele, ele[1:]) if b > a)
    descent = sum(a - b for a, b in zip(ele, ele[1:]) if b < a)
    seg_starts = list(accumulate([0.0] + [s.distance_m for s in route.segments]))
    stretches = problem_stretches(route, seg_starts)
    high, surf = composition_km(route)
    summary = {}
    for reason in ("steps", "not_cyclable", "unpaved", "cobbles"):
        sel = [s for s in stretches if s["reason"] == reason]
        summary[reason] = {"km": round(sum(s["length_m"] for s in sel) / 1000.0, 3),
                           "count": len(sel)}
    summary["unpaved_longer_than_1km"] = sum(1 for s in stretches
                                             if s["reason"] == "unpaved" and s["length_m"] > 1000)
    return {
        "lengths": {"declared_m": route.declared_length_m,
                    "geometric_m": round(geometric_m, 1),
                    "relative_difference": round(rel_diff, 5)},
        "elevation": {"min_m": round(min(p[2] for p in route.points), 1),
                      "max_m": round(max(p[2] for p in route.points), 1),
                      "ascent_m": round(ascent, 1),
                      "descent_m": round(descent, 1),
                      "declared_ascent_m": route.declared_ascent_m,
                      "max_uphill_grade_pct": round(max(grades), 1) if grades else None,
                      "max_downhill_grade_pct": round(min(grades), 1) if grades else None},
        "grade_histogram_km": {k: round(v, 2) for k, v in grade_histogram_km(grades).items()},
        "steep_sections": steep_sections(grades),
        "composition_highway_km": [(k, round(v, 3)) for k, v in high],
        "composition_surface_km": [(k, round(v, 3)) for k, v in surf],
        "problem_stretches": stretches,
        "summary": summary,
    }


def markdown_report(result, source):
    """Readable Markdown rendering of an analyze() result."""
    lines = [f"# Route analysis: {source}", ""]

    def table(title, rows):
        lines.extend([f"## {title}", "", "| metric | value |", "|---|---|"])
        lines.extend(f"| {k} | {v} |" for k, v in rows)
        lines.append("")

    ln, el = result["lengths"], result["elevation"]
    table("Length", [("declared track-length", f"{ln['declared_m']:.0f} m"),
                     ("geometric length (coordinates)", f"{ln['geometric_m']:.1f} m"),
                     ("relative difference", f"{ln['relative_difference'] * 100:+.2f} %")])
    table("Elevation profile",
          [("min elevation", f"{el['min_m']} m"), ("max elevation", f"{el['max_m']} m"),
           ("total ascent (50 m profile)", f"{el['ascent_m']} m"),
           ("total descent (50 m profile)", f"{el['descent_m']} m"),
           ("declared ascend (BRouter)", f"{el['declared_ascent_m']} m"),
           ("max uphill grade (200 m)", f"{el['max_uphill_grade_pct']} %"),
           ("max downhill grade (200 m)", f"{el['max_downhill_grade_pct']} %")])
    lines += ["## Grade histogram (km per 200 m-window grade bin)", "",
              "| grade bin | km |", "|---|---|"]
    lines += [f"| {k} | {v} |" for k, v in result["grade_histogram_km"].items()]
    lines += ["", "## Steep sections (> 12 % uphill, >= 200 m)", ""]
    if result["steep_sections"]:
        lines += ["| start km | length m | max grade |", "|---|---|---|"]
        lines += [f"| {s['start_km']:.2f} | {s['length_m']:.0f} | {s['max_grade_pct']} % |"
                  for s in result["steep_sections"]]
    else:
        lines += ["None."]
    for title, key in (("Way composition: km per highway", "composition_highway_km"),
                       ("Way composition: km per surface", "composition_surface_km")):
        lines += ["", f"## {title}", "", "| value | km |", "|---|---|"]
        lines += [f"| {k} | {v} |" for k, v in result[key]]
    lines += ["", "## Problem stretches", ""]
    for reason in ("steps", "not_cyclable", "unpaved", "cobbles"):
        sel = [s for s in result["problem_stretches"] if s["reason"] == reason][:50]
        lines += [f"### {reason} ({len(sel)} shown)", ""]
        if sel:
            lines += ["| start km | length m | tags | end lat/lon |", "|---|---|---|---|"]
            for s in sel:
                tags = " ".join(f"{k}={v}" for k, v in s["tags"].items())
                lines.append(f"| {s['start_km']:.2f} | {s['length_m']:.0f} | {tags} "
                             f"| {s['end_lat']:.5f}, {s['end_lon']:.5f} |")
        else:
            lines += ["None.", ""]
    sm = result["summary"]
    lines += ["## Summary", "", "| reason | km | count |", "|---|---|---|"]
    lines += [f"| {r} | {sm[r]['km']} | {sm[r]['count']} |"
              for r in ("steps", "not_cyclable", "unpaved", "cobbles")]
    lines += ["", f"Unpaved stretches longer than 1 km: **{sm['unpaved_longer_than_1km']}**", ""]
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser(description="Analyze a BRouter GeoJSON route for home-trainer rideability.")
    parser.add_argument("route", help="BRouter GeoJSON file")
    parser.add_argument("--json", dest="json_out", help="write the full result as JSON to this path")
    args = parser.parse_args()
    result = analyze(load(args.route))
    print(markdown_report(result, args.route))
    if args.json_out:
        with open(args.json_out, "w", encoding="utf-8") as f:
            json.dump(result, f, indent=2)


if __name__ == "__main__":
    main()
