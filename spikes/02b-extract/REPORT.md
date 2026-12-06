# Spike 2b — Extract the trip corridor on the device

**Verdict: GO.** The tablet extracts the corridor straight from the Protomaps daily build and
renders it offline. No PC step, no third-party library.

Date: 2026-12-06. Same corridor as spike 02 (Paris → Berlin, 5 km each side, maxzoom 14).

## What was built

Pure Kotlin/JVM code (`src/main/kotlin/app/pouifte/pmtiles/`), the seed of the app's domain
layer:

| File | Author | Content |
|---|---|---|
| `Pmtiles.kt`, `Hilbert.kt`, `PmtilesReader.kt`, `RangeSource.kt` | worker, reviewed (binary search added) | PMTiles v3 header, varint directories, cumulative Hilbert tile ids, leaf lookup |
| `TileCover.kt` | worker | tiles intersecting the corridor at maxzoom, plus all ancestors |
| `ExtractPlan.kt` | worker, reviewed (`tileBytes` fix) | reads only root + needed leaf directories, dedups shared tiles, merges byte ranges (gap ≤ 64 KB, ≤ 8 MB per request) |
| `HttpRangeSource.kt` | supervisor | JDK `HttpURLConnection`, fails unless 206 with the requested start |

The Android side lives in the spike 02 app (`DeviceExtractor.kt`). It reuses these sources
through `sourceSets`, finds the latest build in `build-metadata.protomaps.dev/builds.json` (builds
are kept one week), downloads on 4 threads, and writes **MBTiles** through Android's SQLite with a
single writer thread. MapLibre 13.8 reads it with `mbtiles://<absolute path>`. Its source code
confirms the TMS row flip and on-the-fly gzip decompression.

## Results

| Check | Result |
|---|---|
| Tile cover vs go-pmtiles | **identical**: 8 642 tiles, no difference either way |
| JVM extraction from `build.protomaps.com` (sequential) | 466 requests, 174.6 MB, 255 s; **all 8 642 tiles byte-identical** to go-pmtiles' archive |
| **On the tablet** (Wi-Fi, 4 threads) | 8 642 tiles, 467 requests, 174.6 MB, **128 s**, MBTiles file 171 MB |
| Rendering the device-made MBTiles | correct (checked on screenshots), 60 fps at z17 / 60° |
| Tests | 20 JVM tests offline; network test on demand (`POUIFTE_REMOTE=1`) |

The map keeps rendering at 60 fps during the extraction.

## Consequences for the app

1. Trip creation = route (ORS) → corridor polygon (port `corridor.py` to Kotlin) → extraction
   into an MBTiles file per trip, about 2 minutes and 175 MB on Wi-Fi for 1 100 km. Show
   progress, allow resuming (not done in the spike: a failure restarts from zero), and warn on
   mobile data.
2. Keep MBTiles as the on-device format: trivial to write with Android SQLite, read natively by
   MapLibre.
3. Attribution "© OpenStreetMap contributors, Protomaps" stored in the MBTiles metadata and shown
   on the map.

## Not done

- Resume after a network failure; disk-space check before starting.
- Porting the corridor polygon (Python) to Kotlin.
