# Backlog

Ideas and requests kept for later, with the context needed to pick them up. Not decisions.

- **3D cyclist instead of the rider dot, male and female models** (user request, 2026-12-06).
  The session camera always follows the rider from behind at a fixed screen point (zoom 17,
  tilt 60°), so an overlay above the map is enough: pre-rendered sprite frames of a 3D model
  pedalling at the measured cadence, or a small 3D renderer in an overlay view. MapLibre Native
  has no 3D model layer. Decide with the session screen. Model licence to check.
- **Picture-in-picture session view** (user request, 2026-12-06, not urgent): keep riding while
  watching a video (e.g. YouTube) with Pouifte in a small floating window on top. Android PiP for
  activities (API 26+, the tablet runs 16). The session already lives in the BLE foreground
  service, so only the screen changes: a compact PiP layout (street image + 2–3 numbers such as
  power, grade, km left); PiP windows have limited interaction, so pause/end stay in the
  notification. To check when implementing: PiP aspect ratio limits, auto-enter on home
  (`setAutoEnterEnabled`, API 31+), and that BLE and the grade commands keep running.
- **Map maxzoom 15 as an option** (2.1× the size, sharper; see spike 02).
- **ERG mode / structured workouts** (from the initial specification, after v1).
