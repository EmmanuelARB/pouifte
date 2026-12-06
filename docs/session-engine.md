# Session engine — design (domain, pure Kotlin)

Written by the supervisor, 2026-12-06. Implemented in `domain/session/`. Android plumbing (BLE
service, UI) only feeds it events and reads its state.

## Inputs (all with a monotonic timestamp in ms, supplied by the caller: the engine never reads
the clock, so tests are deterministic)

- `onPower(watts, t)`: from FE-C page 25 (or Cycling Power), multiplied by the profile's power
  correction factor (default 1.0, specification).
- `onCadence(rpm, t)`: optional; the Noza S does not report it.
- `pause(t)`, `resume(t)`, `finish(t)`.
- `tick(t)`: called about 4–10 times per second by the caller.

## Each tick (when running)

1. Power used = last power received, or **0 if no power for more than 3 s** (trainer lost: the
   virtual rider slows down instead of keeping the last value forever).
2. Grade = `route.profile.gradeAt(progress)` (real grade, 200 m window).
3. `distance = integrator.step(power, grade, dt)`; `progress += distance`, clamped to the route
   length. Reaching the end sets `finishedTrip` (the caller ends the session and marks the trip
   finished).
4. **Trainer grade command** = real grade × difficulty % / 100, clamped to [−10 %, +20 %]. Emitted
   when it differs by ≥ 0.1 % from the last command sent, **and in any case every 5 s**: the Noza S
   never confirms FE-C commands (spike 01), so it is resent.
5. Image trigger: an event each time the progress crosses a multiple of `imageEveryKm`
   (setting, default 1 km).

## While paused

No integration, speed set to 0, time not counted in moving time, no samples recorded. The trainer
command is not resent. On resume, the rider starts again from rest.

## Outputs

- Live state: speed, power, cadence, real grade, session distance, moving time, progress (trip
  km done / remaining), position and heading (for the map camera), elevation.
- **One sample per second of moving time**: t, power, cadence, speed, session distance, progress,
  grade, elevation, lat, lon. They feed `SessionSample` (Room) and the FIT export.
- Summary at the end: moving time, distance, avg/max power, energy (kJ = Σ P·dt / 1000), ascent
  (sum of positive elevation differences between consecutive samples), start/end progress.

## Deliberately not in the engine

Nearest town (separate lookup on the progress), the image fetching itself, persistence.
