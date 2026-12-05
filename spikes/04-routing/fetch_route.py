#!/usr/bin/env python3
"""Fetch a cycling route once, the way Pouifte will: geocode the endpoints, then route.

Standard library only. Writes raw answers under out/ (gitignored) and prints timings.

Usage:
    python3 fetch_route.py "Paris, France" "Berlin, Germany" [--profiles trekking,fastbike]

Services and their terms (checked 2026-12-05):
- Photon (photon.komoot.io): "please be fair - extensive usage will be throttled".
  One query per endpoint, results cached in out/geocode.json.
- BRouter public server (brouter.de): no published quota; one request per profile.
- OpenRouteService (HeiGIT, api.heigit.org) only when ors.apiKey is set in ../../secrets.properties.
  The key is never printed or written to disk.
"""
import argparse
import json
import pathlib
import time
import urllib.error
import urllib.parse
import urllib.request

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "out"
SECRETS = HERE.parent.parent / "secrets.properties"
USER_AGENT = "pouifte-spike/0.1 (personal home-trainer project)"


def http(url, data=None, headers=None, timeout=300):
    req = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT, **(headers or {})})
    start = time.monotonic()
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        body = resp.read()
    return body, time.monotonic() - start


def geocode(query, cache):
    if query in cache:
        return cache[query]
    url = "https://photon.komoot.io/api/?" + urllib.parse.urlencode({"q": query, "limit": 1})
    body, _ = http(url)
    feature = json.loads(body)["features"][0]
    lon, lat = feature["geometry"]["coordinates"]
    cache[query] = {"lon": lon, "lat": lat, "label": feature["properties"].get("name")}
    time.sleep(1)  # stay polite even across consecutive calls
    return cache[query]


def intermediate_points(start, end, leg_km):
    """Points on the straight line between start and end, about leg_km apart.

    The public BRouter server kills any request that runs more than ~2-5 s of CPU
    ("thread-priority-watchdog"), which in practice caps one request near 150 km.
    BRouter snaps each point to the nearest routable way, so a straight-line split
    is good enough for a spike; the app will use user-chosen waypoints instead.
    Linear interpolation in lon/lat is fine at this scale.
    """
    import math
    dx = (end["lon"] - start["lon"]) * math.cos(math.radians((start["lat"] + end["lat"]) / 2))
    dy = end["lat"] - start["lat"]
    straight_km = math.hypot(dx, dy) * 111.2
    n = max(1, math.ceil(straight_km / leg_km))
    return [
        {"lon": start["lon"] + (end["lon"] - start["lon"]) * i / n,
         "lat": start["lat"] + (end["lat"] - start["lat"]) * i / n}
        for i in range(n + 1)
    ]


def brouter_leg(a, b, profile):
    lonlats = f"{a['lon']},{a['lat']}|{b['lon']},{b['lat']}"
    url = "https://brouter.de/brouter?" + urllib.parse.urlencode(
        {"lonlats": lonlats, "profile": profile, "alternativeidx": 0, "format": "geojson"}
    )
    return http(url)


def brouter(start, end, profile, leg_km):
    """Routes leg by leg and merges the legs into one BRouter-shaped GeoJSON."""
    points = intermediate_points(start, end, leg_km)
    coords, messages, length, ascent, total = [], None, 0, 0, 0.0
    for i, (a, b) in enumerate(zip(points, points[1:])):
        body, secs = brouter_leg(a, b, profile)
        total += secs
        feature = json.loads(body)["features"][0]
        props = feature["properties"]
        leg_coords = feature["geometry"]["coordinates"]
        coords += leg_coords if not coords else leg_coords[1:]  # junction point appears twice
        messages = props["messages"] if messages is None else messages + props["messages"][1:]
        length += int(props["track-length"])
        ascent += int(props["filtered ascend"])
        print(f"  leg {i + 1}/{len(points) - 1}: {int(props['track-length']) / 1000:.0f} km in {secs:.1f} s")
        time.sleep(2)  # no published quota: stay gentle
    merged = {"type": "FeatureCollection", "features": [{
        "type": "Feature",
        "properties": {"creator": "pouifte fetch_route.py (merged BRouter legs)", "name": f"brouter_{profile}",
                       "track-length": str(length), "filtered ascend": str(ascent), "legs": len(points) - 1,
                       "messages": messages},
        "geometry": {"type": "LineString", "coordinates": coords},
    }]}
    return json.dumps(merged).encode(), total


def ors_key():
    if not SECRETS.exists():
        return None
    for line in SECRETS.read_text().splitlines():
        if line.strip().startswith("ors.apiKey="):
            return line.split("=", 1)[1].strip() or None
    return None


def ors(start, end, profile, key):
    body = json.dumps({
        "coordinates": [[start["lon"], start["lat"]], [end["lon"], end["lat"]]],
        "elevation": True,
        "extra_info": ["surface", "waytype", "steepness"],
    }).encode()
    # api.openrouteservice.org was shut down in November 2026 (HTTP 410), replaced by api.heigit.org:
    # https://ask.openrouteservice.org/t/deprecating-api-openrouteservice-org-in-favour-of-api-heigit-org/7912
    url = f"https://api.heigit.org/openrouteservice/v2/directions/{profile}/geojson"
    return http(url, data=body, headers={"Authorization": key, "Content-Type": "application/json"})


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("start")
    ap.add_argument("end")
    ap.add_argument("--profiles", default="trekking,fastbike", help="BRouter profiles")
    ap.add_argument("--ors-profiles", default="cycling-regular,cycling-road")
    ap.add_argument("--leg-km", type=float, default=80, help="straight-line km per BRouter request")
    args = ap.parse_args()

    OUT.mkdir(exist_ok=True)
    cache_file = OUT / "geocode.json"
    cache = json.loads(cache_file.read_text()) if cache_file.exists() else {}
    start, end = geocode(args.start, cache), geocode(args.end, cache)
    cache_file.write_text(json.dumps(cache, indent=2, ensure_ascii=False))
    print(f"start {start}\nend   {end}")

    for profile in args.profiles.split(","):
        try:
            body, secs = brouter(start, end, profile, args.leg_km)
        except Exception as e:  # noqa: BLE001 - spike: report and continue
            print(f"brouter {profile}: FAILED {e!r}")
            continue
        path = OUT / f"brouter-{profile}.geojson"
        path.write_bytes(body)
        print(f"brouter {profile}: {secs:.1f} s of requests, {len(body) / 1e6:.1f} MB -> {path.name}")

    key = ors_key()
    if not key:
        print("ors: skipped (no ors.apiKey in secrets.properties)")
        return
    for profile in args.ors_profiles.split(","):
        try:
            body, secs = ors(start, end, profile, key)
        except urllib.error.HTTPError as e:
            print(f"ors {profile}: HTTP {e.code} {e.read()[:300]!r}")
            continue
        path = OUT / f"ors-{profile}.geojson"
        path.write_bytes(body)
        print(f"ors {profile}: {secs:.1f} s, {len(body) / 1e6:.1f} MB -> {path.name}")


if __name__ == "__main__":
    main()
