# Feasibility spikes — summary

The four risks named in the specification, tested on the real hardware (Android tablet,
Android 16, Xplova Noza S). Each spike has its own `REPORT.md`; this page is the overview.

| # | Risk | Verdict | Key result | Report |
|---|---|---|---|---|
| 1 | Connect to the Noza S over BLE, read power, control the grade | **GO**, BLE only | No FTMS: the trainer speaks **FE-C over BLE** (Tacx-style tunnel). Power OK (page 25), grade OK (page 51), felt by the rider. No cadence. **No ANT+ dongle needed.** | `spikes/01-ble-noza/REPORT.md` |
| 2 | Offline map with PMTiles in MapLibre | **GO** | 60 fps on the tablet; corridor 5 km / z14 = 164 MB for 1 087 km; session view zoom 17, tilt 60° | `spikes/02-pmtiles/REPORT.md` |
| 2b | Build that map on the device for any trip | **GO** | The tablet extracts the corridor from the Protomaps daily build into MBTiles: 175 MB in 128 s on Wi-Fi, tiles byte-identical to the reference tool | `spikes/02b-extract/REPORT.md` |
| 3 | Street images along the route | **GO with limits** | Mapillary only (no Google Cloud account): a usable image on 50 % of the km (forward or 360°), gaps up to 51 km, dashcam quality, CC BY-SA | `spikes/03-imagery/REPORT.md` |
| 4 | Cycling route with elevation, free services | **GO** | OpenRouteService `cycling-road` (api.heigit.org): Paris → Berlin in one 0.5 s request, 1 087 km, 0 km unpaved, 2 000 requests/day. BRouter public as fallback (legs of ~100 km) | `spikes/04-routing/REPORT.md` |

## What changed compared with the specification

- **Trainer protocol**: FE-C over BLE instead of FTMS. FTMS stays supported for other trainers.
- **OpenRouteService URL**: `api.openrouteservice.org` was shut down in November 2026; the service
  now lives at `api.heigit.org/openrouteservice`.
- **Offline map**: extracted on the device per trip (Protomaps discourages hotlinking and keeps
  daily builds one week), stored as MBTiles rather than PMTiles.
- **Street View** not tested: no Google Cloud account. Mapillary is the only image source for now.

## Code worth keeping (pure Kotlin, tested)

- `spikes/01-ble-noza/.../protocol/`: FTMS, Cycling Power, FE-C codecs (62 tests).
- `spikes/02b-extract/src/main/kotlin/app/pouifte/pmtiles/`: PMTiles reader, tile cover,
  extraction plan, HTTP range source (20 tests + a network test on demand).
- `domain/` (the real app module). The FIT export was
  validated with Garmin's official decoder (`garmin/fit-python-sdk` 21.223.0, commit `055f547`,
  run once from /tmp, not installed): integrity OK, no decoding error, all fields read back as
  written, on a synthetic file and on the replay of real Noza S power.
