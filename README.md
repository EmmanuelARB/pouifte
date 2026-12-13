# Pouifte

[🇫🇷 Français](README.fr.md) | 🇬🇧 English

Pouifte is an Android tablet app for riding a real route on an indoor smart trainer. You pick a
start and an end, the app builds a cycling route, downloads an offline map and street-level
photos, and you pedal along it. The trainer's resistance follows the gradient of the road, the
speed on screen is computed from your power, and each ride is saved in a history and can be
exported as a FIT file.

<p align="center">
  <img src="docs/screenshots/en/07-ride.png" alt="Ride screen: live map, power, speed, heart rate, street photo" width="100%">
</p>

> Personal project, built for the family's own trainer (Xplova Noza S) and tablet
> (Android 16). It works, but it is not a polished store product.

## Inspiration

The idea came from this video:
https://www.youtube.com/watch?v=MO9frb3jFVw

## Features

- **Profiles**: one per rider (weight, height, bike weight, max heart rate, FTP, difficulty
  factor, 3D cyclist man/woman, interface language). Each profile has its own trips and history.
- **Interface in English, French, Spanish, German and Italian**: a *Language* setting in each profile (default **System**,
  which follows Android's language; any other system language falls back to English). The Spanish, German and Italian translations were machine-generated from the English strings and have not been reviewed by native speakers.
- **Trips prepared on the device**: geocoding of the start and end, cycling route with elevation,
  offline map of the corridor around the route, towns along the way and street photos every
  0.5 / 1 / 2 / 5 km. Preparation is **resumable**: an interrupted download only fetches what is missing.
- **Trainer control over Bluetooth (BLE only, no ANT+ dongle)**: reads power, sends the grade as
  resistance (FE-C for the Noza S; FTMS and Cycling Power codecs for other trainers).
- **Virtual speed**: a physical model (rolling resistance, aerodynamic drag with
  Bassett frontal area, gravity on the real grade, inertia) turns watts into speed.
- **Heart rate and cadence sensors**: standard BLE heart-rate strap (zones by % of max HR) and
  BLE cadence sensor (CSC).
- **Ride screen**: tilted 3D map following an animated cyclist who pedals at
  your cadence, street photo along the route, elevation profile, power / speed / cadence / heart
  rate / grade / calories, picture-in-picture mode.
- **Structured workouts** (ERG mode): 30 workouts (Endurance, Tempo, Intervals, Intense,
  Progressive climb, Pyramid; 15 to 90 min) based on your FTP, with cadence targets and a
  countdown before each step, plus a 20-minute **FTP test**.
- **Threshold hints**: after a ride, the app tells you if your FTP or max heart rate looks
  too low or too high.
- **History**: sessions per profile, power / heart rate / cadence curves, time per heart-rate
  zone, **FIT export** (Garmin, Strava...) shared through the Android share sheet.
- **Fully offline during the ride** (except street photos, fetched online): the map is stored on the device.

## Tour of the app

> Screenshots (English interface) come from the real app on the tablet. Names and body measurements are blurred.
> French screenshots are in [`README.fr.md`](README.fr.md).
> The live ride screens were rendered with simulated sensor values (and, for the workout
> ones, a placeholder street photo) so they can be shown without riding.

### Profiles and trips

| Profiles | Trips of a profile |
|---|---|
| <img src="docs/screenshots/en/01-profiles.png" width="480"> | <img src="docs/screenshots/en/02-trips.png" width="480"> |
| One card per rider, with the settings that change the physics and the workouts. | Progress per trip, **Ride** (free ride) and **Workout**. |

| New profile | New trip |
|---|---|
| <img src="docs/screenshots/en/13-new-profile.png" width="480"> | <img src="docs/screenshots/en/05-new-trip.png" width="480"> |
| Weight and height feed the drag area (Bassett 1999). | Search a start and an end, the app does the rest (route, map, photos). |

### Trip overview

<img src="docs/screenshots/en/03-trip-preview.png" width="100%">

Offline map with the route (done part in green, remaining part in pink), elevation profile with
your position, kilometres and climbing done / left, steepest 200 m grade, average speed, riding
time left at that speed and the next towns.

### Before the ride

<img src="docs/screenshots/en/06-wakeup.png" width="100%">

The wake-up screen connects the trainer, the heart-rate strap and the cadence sensor. Only the
trainer is required. Nothing is recorded until **Start**.

### Riding

| Free ride | Workout |
|---|---|
| <img src="docs/screenshots/en/07-ride.png" width="480"> | <img src="docs/screenshots/en/08-workout.png" width="480"> |
| Grade of the road is sent to the trainer. | The trainer holds the target watts of the step, with the cadence range. |

| Step countdown | End of ride |
|---|---|
| <img src="docs/screenshots/en/09-countdown.png" width="480"> | <img src="docs/screenshots/en/10-summary.png" width="480"> |
| 10 s before a step change: next target and cadence. | Summary and threshold hints (here: FTP probably underestimated). |

### Workouts

<img src="docs/screenshots/en/04-workout-picker.png" width="100%">

Pick a duration (15 / 30 / 45 / 60 / 90 min, or the FTP test) and a style. Targets are a
percentage of the rider's FTP, warm-up and cool-down are included in the total.

### History and settings

| History | Settings |
|---|---|
| <img src="docs/screenshots/en/11-history.png" width="480"> | <img src="docs/screenshots/en/12-settings.png" width="480"> |
| Curves, totals, FIT export and delete. | Street photo step and API keys (stored only on the tablet). |

## How it works

### 1. Creating a trip

1. **Geocoding** of the start and end with [Photon](https://photon.komoot.io).
2. **Routing** with [OpenRouteService](https://openrouteservice.org) (`cycling-road` profile,
   elevation included). [BRouter](https://brouter.de) is the documented fallback.
3. **Offline map**: the tablet extracts the corridor (5 km each side of the route, zoom up to 14,
   over-zoomed to 17) from the latest [Protomaps](https://protomaps.com) daily build using HTTP
   range requests, and stores it as MBTiles (about 175 MB for 1 100 km). A low-zoom overview is added.
4. **Towns** along the route are decoded from the saved map.
5. **Street photos** from [Mapillary](https://www.mapillary.com): one photo id per step along the
   route, forward crop of 360° images.

The route is **frozen** when the first ride starts: geometry, elevation and map never change afterwards.

### 2. Riding

```
 Trainer (BLE) ──power──▶  SessionEngine (pure Kotlin)  ──position, heading──▶ map + 3D cyclist
      ▲                       │  physics: watts + grade → speed                 street photo, charts
      └───── grade / target ──┘  1 sample per second                        ──▶ Room DB + FIT file
```

- Power comes from FE-C page 25; if no power arrives for 3 s the virtual rider slows down.
- The **grade sent to the trainer** is the real grade × the profile's difficulty factor
  (100 % by default), limited to −10 % / +20 %, and re-sent every 5 s because the Noza S never
  acknowledges commands. The grade shown and the physics always use the real grade.
- **Workouts** replace grade simulation by a power target (FE-C page 49, resent every 5 s). Pause
  sends an easy grade, and after the last step the trainer goes back to grade simulation.
- Very short sessions (under 5 min and under 1 km) are not recorded.

More details in [`docs/session-engine.md`](docs/session-engine.md).

### 3. Data

Everything stays on the device, there is no account and no server. Structured data (profiles,
trips, sessions, 1 Hz samples) is stored with Room; bulky per-trip data (route, offline map,
photos list) in plain files deleted with the trip. See [`docs/data-model.md`](docs/data-model.md).

## Architecture

| Module | Content |
|---|---|
| `:domain` | Pure Kotlin/JVM, no Android import: physics, session engine, FE-C / FTMS / Cycling Power / heart-rate / cadence codecs, FIT writer, route and elevation, PMTiles reader and extraction, trip clients (ORS, Photon, Mapillary), workout catalogue, threshold checks. Fully unit-tested. |
| `:app` | Android app: Jetpack Compose UI, Room, DataStore, MapLibre Native, foreground services for the BLE session and for trip preparation. |
| `spikes/` | Feasibility experiments done before the app (BLE, PMTiles, imagery, routing) with their reports. |
| `docs/` | Decisions log, data model, session engine, spikes summary. |

**Main stack**: Kotlin 2.4, Jetpack Compose (Material 3), Room, DataStore, MapLibre Native 13.8,
kotlinx.serialization, minSdk 33.

## Build and run

Requirements: JDK 17, Android SDK (compileSdk 36), an Android 13+ device. A real trainer is
needed to ride.

```bash
./gradlew :domain:test          # pure Kotlin tests, run on a fresh clone
./gradlew :app:testDebugUnitTest
./gradlew :app:installDebug     # install on the connected tablet
```

On first launch, open **Settings** (gear icon) and enter two free API keys:

- an [OpenRouteService](https://openrouteservice.org) key (routing);
- a [Mapillary](https://www.mapillary.com/developer) client token (street photos).

They are stored only in the app's private storage (never committed).

## Status and limits

- Validated on real hardware: BLE link and grade control of the Noza S, live power, heart-rate
  strap, cadence sensor, offline map, resumable preparation, history, FIT export (checked with
  Garmin's official decoder).
- Not verified yet: that the Noza S obeys FE-C power targets (page 49) in workouts.
- Street photo coverage is Mapillary only: a usable image on about 50 % of the kilometres,
  dashcam quality.
- Threshold hints (FTP / max HR) are heuristics to be tuned with real rides.

## Documentation

- [`docs/decisions.md`](docs/decisions.md): decisions log
- [`docs/data-model.md`](docs/data-model.md): data model
- [`docs/session-engine.md`](docs/session-engine.md): session engine
- [`docs/spikes-summary.md`](docs/spikes-summary.md): feasibility spikes
- [`docs/backlog.md`](docs/backlog.md): ideas for later

## Credits and data

- Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors (ODbL),
  [Protomaps](https://protomaps.com) basemap.
- Street photos © Mapillary contributors, CC BY-SA.
- Routing by [OpenRouteService](https://openrouteservice.org) (HeiGIT), geocoding by
  [Photon](https://photon.komoot.io) (Komoot).
- Inspiration: [this video](https://www.youtube.com/watch?v=MO9frb3jFVw).
