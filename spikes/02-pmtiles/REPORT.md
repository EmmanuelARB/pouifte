# Spike 02 — Offline map: PMTiles in MapLibre

**Verdict: GO.** An offline PMTiles corridor renders smoothly on the target tablet with MapLibre.
The Google Maps fallback is not needed. Open question, handled by spike 2b: extracting the
corridor **on the device** when a trip is created.

Date: 2026-12-05/06. Tablet: Android tablet, Android 16, MapLibre Android **13.8.0**
(Vulkan renderer chosen automatically). Map data: Protomaps daily build `20261205.pmtiles`
(basemap v4.15.2, OSM replication 2026-12-05 04:00 UTC, BLAKE3 `275cb5f1…`).

## Tools and files

- `go-pmtiles` 1.31.2, checked against GitHub's SHA-256 asset
  digest `3ed7dbf4…`. The release publishes no checksum file. This is a dev-only tool and is not
  shipped.
- `corridor.py` (worker, 6 tests): buffers the route into a MultiPolygon of overlapping rectangles
  after Douglas-Peucker simplification (21 012 → 451 points). Checked independently: every route
  point is inside the corridor, and so is every point 4 km to its side.
- `app/`: plain-View MapLibre app, with a hand-written minimal style (`assets/style.json`, 13
  layers) and Noto Sans glyphs bundled for offline labels (protomaps/basemaps-assets `028c18f`,
  OFL licence, 3 ranges, 268 KB).
- MapLibre transitive dependencies: okhttp 4.12.0, okio 3.6.0, gson 2.10.1, timber 5.0.1,
  MapLibre geojson/turf 6.0.1 and gestures 0.0.4.

## Corridor size (Paris → Berlin, ORS `cycling-road`, 1 087 km)

| Half-width | Max zoom | Archive | Downloaded | HTTP requests | Time (4 threads, home link) |
|---|---|---|---|---|---|
| 5 km | 13 | 94 MB | 98 MB | 280 | 39 s |
| **5 km** | **14** | **164 MB** | 173 MB | 474 | 63 s |
| 5 km | 15 | 352 MB | 370 MB | 751 | 88 s |
| 2 km | 14 | 98 MB | 103 MB | 534 | 59 s |
| 10 km | 14 | 272 MB | 286 MB | 421 | 61 s |

That is about 0.15 MB per km of route at 5 km / z14.

## Rendering on the tablet

The camera follows the route, driven by a `Choreographer` frame callback. Frame intervals are
measured over 5 s windows:

- 60 fps steady at every zoom (13 to 17) and speed (×1, ×10, ×100) tried: p95 16.6 ms, max 17–28 ms,
  0 % of frames above 33 ms, once the tiles around the start are loaded.
- The first versions felt jerky in bends. This was not a rendering issue: the bearing snapped to
  each 50 m route segment. Fix: the camera looks at the route 300 m ahead and smooths the bearing
  with a 1.5 s time constant. The rider judged the result smooth.
- Edge-to-edge (Android 15+) put the buttons under the navigation bar; system-bar insets fix it.
- Street names were missing (style oversight): added as line-placed labels from zoom 13, with the
  route line drawn below them so the current street name stays readable. Checked on screenshots
  (`adb exec-out screencap`), accents included.

## Chosen session view (rider's choice)

- **Zoom 17, tilt 60°** (MapLibre's maximum), rider dot in the lower middle of the screen, the
  road ahead filling the view. At ×1 (30 km/h) this is the only setting where motion is clearly
  felt.
- **Data maxzoom 14**, over-zoomed to 17. The z15 archive is "clearly sharper but the difference is
  small" and costs 2.1× the size: not worth it. It can become an option later.

## Consequences for the app

1. Map per trip: corridor 5 km each side, maxzoom 14, about 0.15 MB per km, stored with the trip
   and deleted with it.
2. Session camera: zoom 17, tilt 60°, 300 m look-ahead bearing with smoothing, rider dot.
3. Style: keep the hand-written style. It is small and has no JS tooling. Attribution
   "© OpenStreetMap contributors, Protomaps" must be visible on the map.
4. **Spike 2b**: extract the corridor on the device (range requests to the Protomaps build, as
   `pmtiles extract` does), because the build URLs live one week and hotlinking is discouraged.

## Not tested

- Memory use over a long session; tile loading when jumping far along the route (cold cache).
- The map with the street image and the elevation profile on the same screen.
