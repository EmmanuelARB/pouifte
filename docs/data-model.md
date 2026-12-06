# Data model — proposal (to validate, not implemented)

Status: draft written 2026-12-06 from the specification and the spike results. Nothing here is
coded yet. Questions for the user are marked **Q**.

## Principles

- Everything on the device, no account. Room for structured data, DataStore for preferences,
  **plain files for bulky per-trip data** (route geometry, offline map, cached images): SQLite rows
  bring nothing for a 20 000-point polyline read in one piece, and files are deleted with the trip.
- A trip is **frozen** when its first session starts: geometry, elevation and map never change
  afterwards (specification). Before that, waypoints can change and the route is recomputed.
- Progress is a distance along the frozen polyline, in metres.

## Room entities

### `Profile`
| Field | Type | Note |
|---|---|---|
| id | Long | |
| name | String | shown on the profile picker |
| riderMassKg | Double | |
| riderHeightM | Double | used for the drag area (Bassett 1999) |
| bikeMassKg | Double | default 10 |
| difficultyPercent | Int | grade sent to the trainer = real grade × this / 100; default 100. **Q1**: per profile (proposed: family members differ) or one global setting? |
| powerCorrection | Double | per-trainer factor from the specification, default 1.0. **Q2**: kept per profile for v1 (single trainer), or attached to a trainer entity later? |
| createdAt | Instant | |

### `Trip`
| Field | Type | Note |
|---|---|---|
| id | Long | |
| profileId | Long | one owner (no shared trip in v1) |
| name | String | "Paris → Berlin" by default |
| status | enum | `DRAFT` → `PREPARING` (map/images download) → `READY` → `FROZEN` (first session started) → `FINISHED` |
| startLabel / endLabel | String | geocoder labels |
| router | String | e.g. `ors:cycling-road` or `brouter:fastbike`, kept for the record |
| totalDistanceM | Double | from the frozen polyline |
| totalAscentM | Double | from the 50 m-resampled profile |
| progressM | Double | position along the polyline, updated at each session end (and periodically during a session, for crash safety) |
| mapBuild | String? | Protomaps build key, e.g. `20261205.pmtiles` |
| createdAt / frozenAt / finishedAt | Instant? | |

### `Waypoint` (only meaningful while `DRAFT`)
tripId, index, lat, lon, label. Each waypoint is a leg boundary (one routing request per leg; see
spike 04).

### `Session`
| Field | Type | Note |
|---|---|---|
| id | Long | |
| tripId, profileId | Long | profileId kept even if the trip is deleted? **Q3**: deleting a trip deletes its sessions (proposed: no, sessions stay in the history, tripId becomes null) |
| startedAt / endedAt | Instant | |
| movingTimeS | Int | pauses excluded |
| startProgressM / endProgressM | Double | where on the trip the session started and ended |
| distanceM | Double | virtual distance |
| avgPowerW / maxPowerW | Int | |
| energyKj | Double | Σ P·dt |
| ascentM | Double | |
| trainerName | String? | for the record and the FIT export |

### `SessionSample` (1 per second, the "curve" and the FIT export)
sessionId, t (s since start), powerW, cadenceRpm?, speedMps, distanceM, gradePercent, elevationM,
lat, lon. About 3 600 rows per hour: fine for SQLite. Written in batches.

## Per-trip files (`filesDir/trips/<tripId>/`)

| File | Content | Size (Paris → Berlin) |
|---|---|---|
| `route.bin` | frozen polyline: lat, lon, elevation, cumulative distance (float/double arrays, versioned header) | ~0.5 MB |
| `profile.bin` | 50 m-resampled elevation and 200 m-window grade (the physics and the resistance use it) | ~0.2 MB |
| `map.mbtiles` | offline map corridor (spike 2b) | ~170 MB |
| `places.json` | named places along the route with their km position, for "nearest town or stage". **Proposed source: the `places` layer of the map tiles already downloaded**, so offline and free | small |
| `images/` | street images, see Q4 | 0 or ~100 MB |

## DataStore preferences

lastProfileId, imageEveryKm (default 1, setting from the specification), units (km only in v1).

## Questions for the user

- **Q1** difficulty factor per profile or global (proposed: per profile).
- **Q2** power correction per profile for now (proposed) or per trainer.
- **Q3** keep sessions in the history when their trip is deleted (proposed: yes).
- **Q4** street images: fetched **online during the session** (simple, no storage, needs Wi-Fi
  while riding, the Mapillary thumbnail URLs are signed and probably expire so they cannot be
  stored in advance) or **downloaded at trip creation** (offline, ~100 KB × 1 per km ≈ 100 MB for
  Paris → Berlin). Proposed: online during the session, with the next image prefetched.
