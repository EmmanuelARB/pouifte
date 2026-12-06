#!/usr/bin/env python3
"""Street-level imagery coverage (Mapillary) along a cycling route.

Samples one point per kilometre along a GeoJSON LineString, queries the
Mapillary image radius-search endpoint at each sample, and appends one JSON
line per sample to an output file (resumable). All network access is isolated
in fetch() so tests can monkeypatch it.

Standard library only, no network in tests.
"""

import argparse
import json
import math
import statistics
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

R_EARTH = 6371008.8  # mean Earth radius, metres
LOOKAHEAD_M = 30.0   # heading is measured towards a point this far ahead
SECONDS_PER_YEAR_MS = 365.25 * 24 * 3600 * 1000.0

GRAPH_URL = "https://graph.mapillary.com/images"
FIELDS = ("id,captured_at,compass_angle,computed_compass_angle,is_pano,"
          "quality_score,computed_geometry,geometry,thumb_1024_url")


# ---------------------------------------------------------------- geometry

def haversine(lon1, lat1, lon2, lat2):
    """Great-circle distance in metres between two (lon, lat) points."""
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlam = math.radians(lon2 - lon1)
    a = (math.sin(dphi / 2) ** 2
         + math.cos(phi1) * math.cos(phi2) * math.sin(dlam / 2) ** 2)
    return 2 * R_EARTH * math.asin(min(1.0, math.sqrt(a)))


def bearing(lon1, lat1, lon2, lat2):
    """Initial bearing from point 1 to point 2, degrees clockwise from north."""
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    dlam = math.radians(lon2 - lon1)
    y = math.sin(dlam) * math.cos(phi2)
    x = (math.cos(phi1) * math.sin(phi2)
         - math.sin(phi1) * math.cos(phi2) * math.cos(dlam))
    return math.degrees(math.atan2(y, x)) % 360.0


def angle_diff(a, b):
    """Smallest absolute difference between two bearings, in [0, 180]."""
    return abs((a - b + 180.0) % 360.0 - 180.0)


def sample_points(coords, step_m=1000.0):
    """Points every step_m metres along a polyline.

    coords: list of [lon, lat, (ele)] from a GeoJSON LineString.
    Returns a list of dicts {"km", "lat", "lon", "heading"}. The heading is
    the route bearing at the sample, measured towards a point LOOKAHEAD_M
    further along the route; at the very end the previous point is used
    instead (bearing from s-30 m to the sample).
    """
    pts = [(float(c[0]), float(c[1])) for c in coords]
    if len(pts) < 2:
        raise ValueError("route polyline needs at least 2 vertices")
    cum = [0.0]
    for i in range(1, len(pts)):
        cum.append(cum[-1] + haversine(pts[i - 1][0], pts[i - 1][1],
                                       pts[i][0], pts[i][1]))
    total = cum[-1]

    def point_at(s):
        s = min(max(s, 0.0), total)
        # binary search for the segment containing s
        lo, hi = 0, len(cum) - 1
        while lo < hi - 1:
            mid = (lo + hi) // 2
            if cum[mid] <= s:
                lo = mid
            else:
                hi = mid
        seg = cum[hi] - cum[lo]
        if seg <= 0.0:
            return pts[lo]
        t = (s - cum[lo]) / seg
        return (pts[lo][0] + t * (pts[hi][0] - pts[lo][0]),
                pts[lo][1] + t * (pts[hi][1] - pts[lo][1]))

    def heading_at(s):
        if s + LOOKAHEAD_M <= total:
            p1, p2 = point_at(s), point_at(s + LOOKAHEAD_M)
            return bearing(p1[0], p1[1], p2[0], p2[1])
        p0, p1 = point_at(max(0.0, s - LOOKAHEAD_M)), point_at(s)
        return bearing(p0[0], p0[1], p1[0], p1[1])

    samples = []
    km = 0
    while km * step_m <= total:
        s = km * step_m
        lon, lat = point_at(s)
        samples.append({"km": km, "lat": lat, "lon": lon,
                        "heading": heading_at(s)})
        km += 1
    return samples


# ---------------------------------------------------------------- classify

def _image_coords(image):
    geom = image.get("computed_geometry") or image.get("geometry") or {}
    coords = geom.get("coordinates")
    if not coords:
        return None
    return float(coords[0]), float(coords[1])


def _camera_bearing(image):
    for key in ("computed_compass_angle", "compass_angle"):
        val = image.get(key)
        if val is not None:
            return float(val)
    return None


def _pick(candidates, sample_lonlat):
    """Best image among candidates: quality desc, then nearest, then newest."""
    def key(img):
        dist = math.inf
        if sample_lonlat is not None:
            c = _image_coords(img)
            if c:
                dist = haversine(sample_lonlat[0], sample_lonlat[1], c[0], c[1])
        return (-float(img.get("quality_score") or 0.0), dist,
                -float(img.get("captured_at") or 0))
    return min(candidates, key=key)


def classify(answer, heading, now_ms, lat=None, lon=None):
    """Pick the best image for a rider looking along `heading`.

    `answer` is one radius-search response ({"data": [image, ...]}) or a
    bare list of images. Preference order: non-pano images whose camera
    bearing is within 45 deg of the heading ("forward"); else panos, which
    can be shown facing any direction ("pano"); else any image
    ("wrong_direction"). `lat`/`lon` are the sample coordinates, used only
    to compute distance_m.
    """
    none = {"found": False, "id": None, "kind": "none", "age_years": None,
            "distance_m": None, "quality_score": None, "thumb_1024_url": None}
    images = answer.get("data", []) if isinstance(answer, dict) else answer
    if not images:
        return none

    sample = (lon, lat) if lat is not None and lon is not None else None
    forward, panos, others = [], [], []
    for img in images:
        cb = _camera_bearing(img)
        if img.get("is_pano"):
            panos.append(img)
        elif cb is not None and angle_diff(cb, heading) <= 45.0:
            forward.append(img)
        else:
            others.append(img)

    if forward:
        kind, chosen = "forward", _pick(forward, sample)
    elif panos:
        kind, chosen = "pano", _pick(panos, sample)
    else:
        kind, chosen = "wrong_direction", _pick(others, sample)

    captured = chosen.get("captured_at")
    age_years = (None if captured is None
                 else round((now_ms - float(captured)) / SECONDS_PER_YEAR_MS, 2))
    dist = None
    if sample is not None:
        c = _image_coords(chosen)
        if c:
            dist = round(haversine(sample[0], sample[1], c[0], c[1]), 1)
    return {
        "found": True,
        "id": chosen.get("id"),
        "kind": kind,
        "age_years": age_years,
        "distance_m": dist,
        "quality_score": chosen.get("quality_score"),
        "thumb_1024_url": chosen.get("thumb_1024_url"),
    }


# ---------------------------------------------------------------- network

def fetch(lat, lon, token):
    """One Mapillary radius search (50 m, limit 5). Isolated for tests.

    Retries once after 60 s on HTTP 429 or on a JSON error with code 4
    ("Application request limit reached"). The token goes only in the
    Authorization header, never in the URL or any output.
    """
    url = GRAPH_URL + "?" + urllib.parse.urlencode({
        "lat": lat, "lng": lon, "radius": 50, "limit": 5, "fields": FIELDS})
    for attempt in (0, 1):
        req = urllib.request.Request(
            url, headers={"Authorization": "OAuth " + token,
                          "User-Agent": "pouifte-spike/0.1 (personal project)"})
        try:
            with urllib.request.urlopen(req, timeout=30) as resp:
                return json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as err:
            body = err.read().decode("utf-8", "replace")
            retry = err.code == 429
            if not retry:
                try:
                    code = json.loads(body).get("error", {}).get("code")
                    retry = str(code) == "4"
                except ValueError:
                    pass
            if retry and attempt == 0:
                time.sleep(60)
                continue
            raise
    raise RuntimeError("unreachable")  # pragma: no cover


# ---------------------------------------------------------------- token

def read_token(path):
    """Extract the token from the `mapillary.token=...` line of a properties file."""
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if line.startswith("mapillary.token="):
                return line.split("=", 1)[1].strip()
    raise ValueError("no mapillary.token= line found in token file")


# ---------------------------------------------------------------- CLI run

def load_jsonl(path):
    records = []
    with open(path, "r", encoding="utf-8") as fh:
        for line in fh:
            line = line.strip()
            if not line:
                continue
            try:
                records.append(json.loads(line))
            except ValueError:
                pass  # tolerate a truncated line from an interrupted run
    return records


def run(route_path, out_path, token, step_m=1000.0, limit=None, sleep=0.05):
    with open(route_path, "r", encoding="utf-8") as fh:
        route = json.load(fh)
    geom = route["features"][0]["geometry"]
    samples = sample_points(geom["coordinates"], step_m=step_m)

    done = set()
    try:
        for rec in load_jsonl(out_path):
            km = rec.get("km")
            if isinstance(km, int):
                done.add(km)
    except FileNotFoundError:
        pass

    pending = [s for s in samples if s["km"] not in done]
    print(f"{len(samples)} samples, {len(done)} already done, "
          f"{len(pending)} to fetch", file=sys.stderr)
    now_ms = time.time() * 1000.0
    processed = 0
    with open(out_path, "a", encoding="utf-8") as out:
        for i, s in enumerate(pending):
            if limit is not None and processed >= limit:
                break
            if i > 0 and sleep > 0:
                time.sleep(sleep)
            images = fetch(s["lat"], s["lon"], token)
            result = classify(images, s["heading"], now_ms,
                              lat=s["lat"], lon=s["lon"])
            out.write(json.dumps({"km": s["km"], "lat": round(s["lat"], 7),
                                  "lon": round(s["lon"], 7),
                                  "heading": round(s["heading"], 1),
                                  **result}) + "\n")
            out.flush()  # resume-safe: every finished sample is on disk
            processed += 1
            if processed % 50 == 0:
                print(f"progress: {processed}/{len(pending)} samples "
                      f"(km {s['km']})", file=sys.stderr)
    print(f"done: {processed} new samples", file=sys.stderr)


# ---------------------------------------------------------------- report

def longest_gaps(records, top=10):
    """Longest stretches of consecutive km without a usable image.

    A km counts as unusable when its line is absent (interrupted run) or its
    kind is neither "forward" nor "pano". Returns [(start_km, length_km), ...].
    """
    if not records:
        return []
    kms = [r["km"] for r in records if isinstance(r.get("km"), int)]
    if not kms:
        return []
    lo, hi = min(kms), max(kms)
    usable = {r["km"] for r in records
              if r.get("kind") in ("forward", "pano")}
    gaps, run_start = [], None
    for km in range(lo, hi + 1):
        if km not in usable:
            if run_start is None:
                run_start = km
        elif run_start is not None:
            gaps.append((run_start, km - run_start))
            run_start = None
    if run_start is not None:
        gaps.append((run_start, hi + 1 - run_start))
    gaps.sort(key=lambda g: (-g[1], g[0]))
    return gaps[:top]


def summarize(records):
    """Markdown coverage summary for a jsonl of classify results."""
    n = len(records)
    if n == 0:
        return "# Mapillary coverage report\n\n(no samples)\n"
    kinds = ["forward", "pano", "wrong_direction", "none"]
    kind_counts = {k: 0 for k in kinds}
    for r in records:
        kind_counts[r.get("kind") if r.get("kind") in kinds else "none"] += 1
    usable = [r for r in records if r.get("kind") in ("forward", "pano")]
    found = [r for r in records if r.get("found")]

    ages = {"< 1": 0, "1-3": 0, "3-5": 0, "> 5": 0}
    for r in usable:
        a = r.get("age_years")
        if a is None:
            continue
        if a < 1:
            ages["< 1"] += 1
        elif a < 3:
            ages["1-3"] += 1
        elif a < 5:
            ages["3-5"] += 1
        else:
            ages["> 5"] += 1
    n_ages = sum(ages.values())

    dists = [r["distance_m"] for r in usable
             if isinstance(r.get("distance_m"), (int, float))]

    def pct(x):
        return f"{100.0 * x / n:.1f}%"

    lines = [
        "# Mapillary coverage report",
        "",
        f"- samples: {n}",
        f"- with any image: {pct(len(found))}",
        "- per kind: " + ", ".join(
            f"{k}: {pct(kind_counts[k])}" for k in kinds),
        f"- usable (forward or pano): {pct(len(usable))}",
    ]
    if n_ages:
        lines.append("- age of usable images: " + ", ".join(
            f"{b}: {100.0 * c / n_ages:.1f}%" for b, c in ages.items()))
    if dists:
        lines.append(
            f"- median distance of usable images: {statistics.median(dists):.1f} m")
    lines.append("")
    lines.append("Longest stretches without usable image (top 10):")
    lines.append("")
    lines.append("| start km | length km |")
    lines.append("|---|---|")
    for start, length in longest_gaps(records):
        lines.append(f"| {start} | {length} |")
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------- main

def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Mapillary street-level coverage along a cycling route")
    parser.add_argument("route", nargs="?", help="route GeoJSON (LineString)")
    parser.add_argument("out", nargs="?", help="output JSONL (append/resume)")
    parser.add_argument("--token-file",
                        help="properties file containing mapillary.token=...")
    parser.add_argument("--step-m", type=float, default=1000.0,
                        help="sampling step in metres (default 1000)")
    parser.add_argument("--limit", type=int, default=None,
                        help="max samples to fetch in this run")
    parser.add_argument("--sleep", type=float, default=0.05,
                        help="seconds between requests (default 0.05)")
    parser.add_argument("--report", metavar="OUT.jsonl",
                        help="print a Markdown summary instead of fetching")
    args = parser.parse_args(argv)

    if args.report:
        sys.stdout.write(summarize(load_jsonl(args.report)))
        return 0
    if not (args.route and args.out and args.token_file):
        parser.error("need ROUTE OUT --token-file, or --report OUT.jsonl")
    token = read_token(args.token_file)
    run(args.route, args.out, token, step_m=args.step_m,
        limit=args.limit, sleep=args.sleep)
    return 0


if __name__ == "__main__":
    sys.exit(main())
