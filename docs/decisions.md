# Decisions log

Decisions taken after the initial specification, with their reason. Newest first.

## 2026-12-13 (French / English interface)

- **Language is a profile setting** (`profile.language`, Room v5): `system` (default, follows
  Android), `fr` or `en`. Applied with the platform per-app locale (`LocaleManager`, API 33+,
  declared in `res/xml/locales_config.xml`); the app follows the last used profile, so choosing a
  profile (or editing the current one) recreates the activity in that language. Any other system
  language falls back to English.
- **Resources**: `res/values/strings_<area>.xml` is English (fallback), `res/values-fr/` the
  original French wording, one pair of files per screen area, string names prefixed by area.
- **`:domain` texts** (workout names/descriptions, threshold hints) cannot use Android resources:
  they are translated in the domain through `domain/i18n/Lang` (`EN`/`FR`), passed as a required
  `lang` parameter (`WorkoutCatalog.*`, `ThresholdCheck.evaluate`). Workout ids do not depend on
  the language (they are stored in the database).
- **Known coupling**: `SessionUiState.trainerConnected` / `LinkStatus` still recognise link states
  by their text ("Prêt"/"Ready", failure words in both languages). A structured status enum would
  be cleaner.
- Translation work was done by delegated workers, reviewed and compiled by the supervisor.

## 2026-12-06 (resumable preparation)

- **The files on disk are the preparation state**: `route.bin` (routing done), rows in
  `map.mbtiles` (tiles downloaded), `places.json`, `images.json`. A preparation that fails keeps
  what it stored and only refetches the missing tiles; the MBTiles writer reopens the partial
  archive (`CREATE TABLE IF NOT EXISTS`) and replaces metadata instead of appending it.
  Nothing is deleted on failure any more (that was the earlier behaviour, and it defeated resume).
- **Verified on the tablet** (interrupted at 200 tiles, then resumed): 900 tiles in total, 21 towns
  identical to a complete run, 51 images, 87 s instead of 150 s.
- Two defects found by that test: tiles were committed only every 500 (a kill threw away 9 MB and
  left 0 tiles — now every 100), and a killed preparation left the trip in PREPARING for ever
  (now reset to DRAFT at startup, and the list offers "Reprendre").
- **Towns are decoded from the saved archive**, not from the tiles streamed in the current run: a
  resumed run downloads only the missing tiles, so the stream is incomplete and gave 9 towns
  instead of 21.

## 2026-12-06 (history)

- **History screen**: sessions per profile, one session with power and heart-rate curves, time per
  cardio zone, and the FIT file shared through FileProvider (Android refuses `file://` since 7).
  Verified on the tablet: 151-point power curve, 96-point HR curve (absent values skipped so a late
  strap does not drag the scale), zones Z1 69 % / Z2 31 %, share sheet lists the FIT file.
- **Calories fallback**: sessions recorded before the calories field show `Energy.kcalFromWorkKj`
  of their stored mechanical work, instead of a misleading 0.
- Test sessions produced during development were deleted from the device database (app stopped,
  WAL checkpointed, file pushed back, then verified): 17 rows and their samples removed.

## 2026-12-06 (heart rate)

- **Cardio strap: standard BLE Heart Rate service** (0x180D/0x2A37), on a separate GATT link from
  the trainer; a missing strap only changes a status label. Verified on the tablet: strap
  "41490-1" paired, 92-114 bpm on screen, zones Z1/Z2 with max HR 180, 96 samples out of 103 with
  heart rate, FIT session avg 103 / max 114 bpm.
- **Zones by % of max heart rate** (user decision): Z1 50-60, Z2 60-70, Z3 70-80, Z4 80-90,
  Z5 90-100+ %. Max HR is a profile field (180 for "Dad").
- **Calories from mechanical work**, not from heart rate: 1 kJ ≈ 1 kcal (efficiency 0.24, and
  0.24 × 4.184 ≈ 1.004), the value bicycle computers show. Written to `session.total_calories`.

## 2026-12-06 (session screen)

- **BLE scan must stay unfiltered**: a bonded Noza S stops advertising its FE-C service UUID, so a
  scan filter on `6e40fec1` makes the trainer invisible (`TrainerConnection`). Spike 01 scanned
  unfiltered, which is why it worked. Kept: match on name ("NOZA") or FE-C UUID in the scan record.
- **Live power proven in the app (2026-12-06, real ride on the Noza S)**: page 25 arrives
  (census: 0x10/0x19/0x50/0x51), power 52 → 115 W in the screen, speed 4.4 → 10.2 km/h on a 4.5 %
  gradient, batch 4.5 → 3.8 % following the route. Session recorded: 151 s, 180 m, avg 48 W,
  max 144 W, 7.2 kJ, 7 m D+, 151 samples; FIT export valid (independent decoder: CRC ok, sport
  cycling, sub_sport virtual_activity). Earlier zeroed sessions were idle trainer, not a bug in
  the link.

## 2026-12-06 (user, after the spikes)

- **Riding position: hoods** (Cd 1.0 × Bassett 1999 frontal area; CdA ≈ 0.34 m² at 1.78 m / 75 kg).
- **Data model** as proposed in `docs/data-model.md`: difficulty and power correction per profile;
  sessions kept in the history when their trip is deleted; street images fetched online during the
  session (image ids chosen at trip creation).
- **Street images: Mapillary only for v1**; the last image stays on screen through gaps. Street
  View postponed.
- **Allowed**: `kotlinx-serialization-json` 1.11.0 (+ serialization plugin) in `domain/`; one
  run of Garmin's official FIT decoder on our export; starting the Android `:app` module.

## 2026-12-06

- **Offline map extracted on the device into MBTiles** (Android SQLite, read by MapLibre with
  `mbtiles://`), from the latest Protomaps daily build, 4 download threads. ~2 min and ~175 MB
  for 1 100 km on Wi-Fi. See `spikes/02b-extract/REPORT.md`.

## 2026-12-05

- **Offline map: corridor 5 km each side, maxzoom 14** (~0.15 MB per km), over-zoomed to 17. z15
  is sharper but 2.1× bigger: not worth it for now. See `spikes/02-pmtiles/REPORT.md`.
- **Session camera: zoom 17, tilt 60°**, bearing looking 300 m ahead and smoothed (1.5 s),
  rider dot in the lower middle of the screen ("third-person" view).

- **Any trip, built in the app.** Paris → Berlin is only the spikes' test case. Geocoding,
  routing, corridor and offline map extraction all run on the device when a trip is created.
- **Offline map = in-app extraction** of the trip corridor from the Protomaps daily build, by HTTP
  range requests (same principle as `pmtiles extract`), stored on the device. Not reading the
  map live from their server: Protomaps discourages hotlinking and keeps daily builds one week.
  Spike 2b checks it. Our reading: a one-off extraction per trip is not hotlinking (not a written
  permission).

- **ORS key exposure accepted**: the key was printed once in an agent session and cannot be
  regenerated. Free key, no billing: the worst case is a used-up daily quota, with BRouter as the
  fallback. If foreign usage shows up, delete it and create another.

- **Router: OpenRouteService `cycling-road`** via `api.heigit.org/openrouteservice/v2/directions`
  (the old `api.openrouteservice.org` is shut down). BRouter public `fastbike`, split in ~100 km
  legs, is the fallback. See `spikes/04-routing/REPORT.md`.

- **No Google Cloud account yet.** Spike 3 (street images) will start with Mapillary. Street View is
  only tested if an account is created later.
- **Grade difficulty factor**: a setting that scales the grade sent to the trainer, **100 % by
  default**. The displayed grade and the physics model always use the real grade; only the
  resistance command is scaled.
- **Trainer protocol: FE-C over BLE first** (Tacx-style tunnel `6e40fec1`), FTMS as the standard
  path for other trainers. The Xplova Noza S has no FTMS service but accepts FE-C page 51 grade
  commands over BLE. **No ANT+ USB dongle.** See `spikes/01-ble-noza/REPORT.md`.
- **Power source: FE-C page 25**, Cycling Power only as a fallback (the Noza S sends malformed
  Cycling Power frames whose power field is nevertheless correct).
- **Cadence may be missing**: the Noza S does not report it; the session screen shows "—".

- **Settings screen** (gear on the profile list): street image step 0.5 / 1 / 2 / 5 km, 1 km by
  default. Applied when a trip is prepared and stored with its images (`stepKm`), so the session
  triggers images on the same grid; trips prepared earlier keep 1 km.
- **Mobile data warning** before a preparation (`isActiveNetworkMetered`), quoting ~175 MB.
  The real size is only known after the plan, so the figure is a typical one.
- **Session deletion** from its detail screen: row, samples (FK cascade) and exported FIT file.
  The trip's progress is not rolled back.
- **PiP**: the activity declares `supportsPictureInPicture`; auto-enter on Home (API 31+) is armed
  only while the session screen is shown, plus a "Petite fenêtre" button. The PiP layout is the
  map with the cyclist, power, grade and km left. The BLE session lives in its service, unaffected.
- **3D cyclist** = procedural skeleton (two-bone leg IK on a crank angle, pinhole camera), drawn
  as a Compose overlay at the rider's screen point, pedalling at the measured cadence. No model
  file, hence no licence. Male/female chosen per profile (`riderFemale`, schema v3).

- **Cadence sensor over BLE CSC (0x1816 / 0x2A5B), crank data only**, verified on the tablet with a
  Coospo-type `BK6LC-…` sensor: it advertises 0x1816 and sends crank-only frames (flags 0x02) about
  every second, repeating the last event time while the cranks are still. Cadence comes from
  the crank deltas; no new event for 2.5 s means 0 rpm. The sensor takes priority over the
  trainer's cadence for 3 s after its last value. Sniff with `adb logcat -s CadenceSensor`.
- **Wake-up screen** between "Rouler" and the ride: the session service opens the trainer, strap
  and cadence links, but the engine, the session row and the trip's FROZEN status only start on
  "Commencer" (`ACTION_BEGIN`). Only the trainer is required; "Annuler" drops everything without
  recording anything, "Relancer la recherche" rescans the devices not yet connected.
- **Trip preview screen** (tap a ready/started/finished trip in the list): offline map framed on
  the route (done part green, remaining pink, rider marker), elevation area with the rider's
  position, stats (km done/left, D+ done/left scaled to the trip's total, D-, altitudes, steepest
  200 m grade, finished sessions, average speed and the riding time left at that speed, next
  towns) and the "Rouler / Reprendre" button. Landscape: map left, details right.
- **Low zoom fill** (`LowZoomFill`): zoom 0–7 over the route's bounding box (+ margin), ~25 tiles,
  added to the trip's MBTiles from the same Protomaps build so the overview map has no blank
  around the corridor. Done after a preparation, or the first time an older trip's preview opens
  (marker `lowzoom.done`); skipped silently when offline.
- **Training mode ("Entraînement")**, next to "Rouler" (trips list and trip preview). Choose a
  duration (15/30/45/60/90 min, total time) and a style (Endurance, Tempo, Fractionné, Intense,
  Montée progressive, Pyramide) from a fixed catalogue (`WorkoutCatalog`, 30 workouts); 5 min
  warm-up + 5 min cool-down inside the total, none for the 15 min ones. Targets are % of the
  profile's **FTP** (new field, schema v4, rounded to 5 W). The trainer is held at target watts
  (FE-C page 49, resent every 5 s) instead of grade simulation; the engine is unchanged, so the
  cyclist moves with the real watts and the real grade. Pause sends grade 0 (easy spin), resume
  resends the target. After the last step the trainer goes back to grade simulation and the ride
  continues freely. No in-ride controls (no ±%, no skip). The session stores `workoutId` and the
  history shows it. Not yet verified: that the Noza S obeys page 49.
- **FTP test and threshold check**: `WorkoutCatalog.ftpTest()` (43 min: warm-up, two openers, 5 min
  easy, 20 min *free* effort, cool-down; id `ftp-test`, not in the style x duration grid). A `free`
  step sends no ERG target: the trainer is put in flat grade simulation (0 %) and the rider sets
  the effort. It works without a stored FTP (warm-up targets are then free too). Result = 95 % of
  the mean power of the 20 min, offered with a "save in profile" button. At the end of every ride
  the session screen now stays on a summary (it used to close at once) showing the result and
  `ThresholdCheck` warnings: FTP probably higher (best 20 min x 0.95 or 60 min >= 105 % of FTP in
  this ride or the last 10 of 60 days; or a >= 5 min block at >= 85 % FTP ridden at <= 68 % max HR),
  FTP probably lower (a >= 5 min block at <= 95 % FTP, really ridden, at >= 92 % max HR), max HR
  probably higher (a HR held 5 s above the profile's max). Wording: "au regard de cet entraînement
  [et des précédents] il est probable que ...". The HR-based FTP checks only look at the current
  ride. Thresholds are untested heuristics, to tune with real rides.
- **Cadence targets in workouts**: each step may carry a cadence range (warm-up 80–90, steady
  blocks 85–95, hard efforts 90–100, 30 s sprints 105–115, recoveries free). Shown in the ride
  panel against the real cadence (green inside, orange with an arrow outside). Advisory only,
  nothing is enforced on the trainer.
- **Step countdown**: during the last 10 s of a step a big overlay on the map reads
  "Passage à X W dans 10… 9…" with the next step's name and cadence (compact version in PiP).
