#!/usr/bin/env python3
"""Summarise an OpenRouteService GeoJSON route with the same metrics as analyze_route.py.

ORS gives no OSM tags, only coded "extras" (ranges of point indices -> value). Code tables from
https://github.com/GIScience/openrouteservice/tree/main/docs/api-reference/endpoints/directions/extra-info

Usage: python3 summarize_ors.py out/ors-cycling-road.geojson
"""
import json
import sys

import analyze_route as ar

SURFACE = {0: "unknown", 1: "paved", 2: "unpaved", 3: "asphalt", 4: "concrete", 6: "metal", 7: "wood",
           8: "compacted", 10: "gravel", 11: "dirt", 12: "ground", 13: "ice", 14: "paving_stones",
           15: "sand", 17: "grass", 18: "grass_paver"}
WAYTYPE = {0: "unknown", 1: "state road", 2: "road", 3: "street", 4: "path", 5: "track", 6: "cycleway",
           7: "footway", 8: "steps", 9: "ferry", 10: "construction"}
UNPAVED = {"unpaved", "compacted", "gravel", "dirt", "ground", "sand", "grass", "grass_paver"}


def km_per_value(extra, names, cumulative):
    km = {}
    for start, end, value in extra["values"]:
        name = names.get(value, f"code {value}")
        km[name] = km.get(name, 0.0) + (cumulative[end] - cumulative[start]) / 1000
    return dict(sorted(km.items(), key=lambda kv: -kv[1]))


def stretches(extra, names, wanted, cumulative, min_m=1000):
    out = []
    for start, end, value in extra["values"]:
        name = names.get(value)
        length = cumulative[end] - cumulative[start]
        if name in wanted and length >= min_m:
            out.append((round(cumulative[start] / 1000, 1), round(length), name))
    return sorted(out, key=lambda s: -s[1])


def main(path):
    feature = json.load(open(path))["features"][0]
    props = feature["properties"]
    points = [tuple(c) for c in feature["geometry"]["coordinates"]]
    route = ar.Route(points=points, segments=[], declared_length_m=props["summary"]["distance"],
                     declared_ascent_m=props.get("ascent", 0.0))
    cumulative = ar.cumulative_distances_m(route)
    result = ar.analyze(route)
    extras = props["extras"]
    print(f"# {path}\n")
    print(f"- length: {props['summary']['distance'] / 1000:.0f} km (declared), "
          f"{cumulative[-1] / 1000:.0f} km (geometric)")
    print(f"- ascent declared {props.get('ascent')} m; elevation {result['elevation']}")
    print(f"- grade histogram km: {result['grade_histogram_km']}")
    print(f"- steep sections: {result['steep_sections']}")
    surface = km_per_value(extras["surface"], SURFACE, cumulative)
    print(f"- surface km: { {k: round(v) for k, v in surface.items()} }")
    print(f"- unpaved km: {sum(v for k, v in surface.items() if k in UNPAVED):.0f}")
    print(f"- waytype km: { {k: round(v) for k, v in km_per_value(extras['waytype'], WAYTYPE, cumulative).items()} }")
    print(f"- unpaved stretches >= 1 km: {stretches(extras['surface'], SURFACE, UNPAVED, cumulative)}")
    print(f"- steps/footway/ferry >= 0 m: "
          f"{stretches(extras['waytype'], WAYTYPE, {'steps', 'footway', 'ferry'}, cumulative, 0)[:10]}")


if __name__ == "__main__":
    main(sys.argv[1])
