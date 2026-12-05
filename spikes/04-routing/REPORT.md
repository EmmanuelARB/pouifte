# Spike 04 — Routing Paris → Berlin

**Verdict: GO with BRouter public, `fastbike` profile, split into legs of about 100 km.**
OpenRouteService comparison is pending (API key not yet created).

Date: 2026-12-05. Scripts: `fetch_route.py` (geocoding + routing, written by the supervisor),
`analyze_route.py` (analysis, written by a worker, rules corrected by the supervisor, 12 tests).
Raw routes and reports stay in `out/` (gitignored, about 2 MB per route).

## Services and their terms (checked on the official pages, 2026-12-05)

| Service | Terms | Fit for Pouifte |
|---|---|---|
| Photon `photon.komoot.io` | "please be fair - extensive usage will be throttled"; no availability guarantee | OK: a handful of queries per trip, cached |
| Nominatim (OSMF) | **max 1 request/s**, identifying User-Agent, visible attribution, cache results; periodic app requests discouraged ([policy](https://operations.osmfoundation.org/policies/nominatim/)) | OK as a fallback with the same discipline |
| BRouter `brouter.de` | no published quota; **each request is killed after ~2–5 s of CPU** ("thread-priority-watchdog") | OK if the route is split into legs |
| OpenRouteService (HeiGIT) | free key required, sign-up now on `account.heigit.org` | quotas to read from the dashboard |

## Measured on BRouter public

- A single Paris → Berlin request fails: `operation killed by thread-priority-watchdog after 2 seconds`.
- One leg is accepted up to roughly 150 km of road (87 km in 3.2 s, 155 km in 5.2 s); 180 km and
  260 km were killed.
- Split on straight-line points, merged into one track:

| Profile | Legs | Request time | Length | Unpaved | Steep (> 12 % over 200 m) |
|---|---|---|---|---|---|
| `fastbike` | 11 × ~80 km straight line | 11.5 s | **1 137 km** | **8 km** (2 stretches > 1 km) | 1 section, max 13.6 % |
| `trekking` | 21 × ~50 km straight line (80 km legs were killed) | 10.8 s | 1 281 km | **168 km** (43 stretches > 1 km) | 4 sections, max 16.7 % |

`fastbike` route composition: 820 km tagged asphalt, plus 270 km with no surface tag, 237 of which
are tertiary/secondary/primary roads, so paved in practice. `trekking` uses 292 km of tracks and
169 km of paths (signed bike routes, often gravel).

Elevation: the route stays between 30 and 630 m. 85–90 % of the distance is between −4 % and
+4 %, and only a few hundred metres exceed 12 %. That is realistic, with no absurd spikes.
Total ascent from the 50 m-resampled profile is ~10.9 km against BRouter's filtered 8.0 km: SRTM
noise, irrelevant for resistance control, which uses the 200 m-window grade.

## Why `fastbike` fits a virtual trip

On a home trainer traffic does not matter, but the route must be paved, plausibly ridden on a
road bike, and well covered by street imagery. Main roads have the best Street View and Mapillary
coverage. `trekking` optimises for quiet roads and bike paths, which is the opposite trade-off here.

## Impracticable sections found

- Start in central Paris: Photon's "Paris" point (Île de la Cité) snaps to a few metres of
  `highway=steps` and footway. This is cosmetic. The app should let the user pick the exact start
  point on the map.
- `fastbike`: one 5.3 km `track` with `surface=ground` (km 516, near 50.51 N 7.33 E), one 1.5 km
  untagged track (km 943), a few short paths. These are exactly the cases the specification fixes
  with a waypoint, before the first session.
- 16 km of cobbles/setts in short pieces: acceptable (the virtual ride does not feel them).

## Consequences for the app

1. Route = **list of legs computed once, then frozen**. Each leg is one BRouter request. The
   waypoints the user adds become leg boundaries, which matches the "fix with a waypoint, never a
   full recompute" rule.
2. Show the problem stretches (unpaved > 1 km, steps, not cyclable) on the map before the trip
   starts, each one with a "add a waypoint here" action.
3. Store the 50 m-resampled elevation and the 200 m grade with the frozen polyline (the physics
   and the resistance use it). 1 137 km at 50 m is ~23 000 points, which is small.
4. Fallback if brouter.de becomes unavailable: self-hosted BRouter (Java, segment files per
   5° × 5° tile) or ORS. To be decided only if needed.

## Still to do

- OpenRouteService: run `fetch_route.py` again once `ors.apiKey` is in `secrets.properties`, and
  compare length, surfaces and response time. Quotas to read from the HeiGIT dashboard.
- Elevation quality is checked statistically only. A visual check of the profile will come with
  the map spike.
