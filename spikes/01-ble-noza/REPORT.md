# Spike 01 — Xplova Noza S over Bluetooth LE

**Verdict: GO for BLE.** Power reading and grade control both work from the target tablet,
without ANT+ hardware. **The ANT+ USB OTG dongle is not needed.**

Date: 2026-12-05. Tablet: Android tablet, Android 16.
Trainer: Xplova Noza S, advertised as `NOZA-S <serial>`. Raw logs stay local in `logs/`
(gitignored: they contain nearby devices' names and MAC addresses).

## What the trainer exposes

GATT table read on connection:

| Service | Use for Pouifte |
|---|---|
| `0x1818` Cycling Power (Measurement notify, Feature, Sensor Location) | Power reading (fallback) |
| `6e40fec1-…` FE-C over BLE (`fec2` notify, `fec3` write) | **Power reading and grade control** |
| `6e400001-…` Nordic UART | Unused |
| `0xFE59` Nordic DFU (firmware update) | **Never touch** |
| Device Information, Generic Access/Attribute | — |

- **No FTMS** (`0x1826`): the earlier doubt is confirmed. FTMS-only apps can read power but cannot
  control the trainer; Zwift drives it through FE-C over BLE.
- Advertising carries `1818` and `fec1`, so a scan filter on these two UUIDs is enough.

## FE-C over BLE, as observed

- Each notification/write is one raw 13-byte ANT message:
  `A4 09 <msgId> <channel> <8-byte data page> <checksum>`.
- Checksum = XOR of the 12 preceding bytes **including** the `A4` sync byte. This was checked on
  every frame received. Two open-source references compute it differently: pycycling uses a sum,
  qdomyos-zwift a sum + 1. Our XOR form matches the trainer's own frames, and the trainer accepted
  our commands with it.
- Trainer → app: acknowledged messages (`0x4F`) on channel `0x00`, cycling through pages 16 (general
  FE data), 25 (trainer data, ~4 Hz) and 80/81 (manufacturer/product).
- App → trainer: page 51 *Track Resistance* on channel `0x05` (Tacx convention), for example
  +5 % = `A4 09 4F 05 33 FF FF FF FF 14 50 FF 6F`. Every write was acknowledged at GATT level
  (status 0).

## Results

| Check | Result |
|---|---|
| Pairing from the tablet (Zwift closed) | OK, ~1.5 s connect, ~1 s service discovery |
| Power | OK. FE-C page 25 and Cycling Power agree (e.g. 125 W vs 125–126 W) |
| Cadence | **Not reported** (`0xFF` in page 25, no crank data in CPS) |
| Grade control (page 51) | **OK**, felt immediately by the rider. The power the rider produced at each grade setting: −5 % ≈ 34 W, 0 % ≈ 38 W, +5 % ≈ 107 W, +10 % ≈ 123 W |
| Command status (page 70 → 71) | **Never answered**. The trainer executes but does not confirm, so we cannot rely on page 71 |
| Trainer status bits | Constantly `0b11` ("power / resistance calibration required"); it did not prevent control |
| FE state | 3 (IN_USE) while riding |

Rider feedback: "ça marche nickel, c'est rude 10 %".

## Anomalies to keep in mind

- **Cycling Power frames are malformed**: always 20 bytes with flags `0x0100` (Extreme Angles
  present), the tail filled with leftover bytes from FE-C frames. The power field itself is
  correct. Decision: **FE-C page 25 is the power source**; Cycling Power is only a fallback.
- **No cadence**: the session screen must show "—" for cadence on this trainer, unless a cadence
  sensor is added later (Cycling Speed and Cadence, `0x1816`).
- **No command acknowledgement**: the app should resend the current grade periodically (for
  example on every grade change and every few seconds) rather than wait for page 71.

## Not yet tested

- **Bluetooth surviving screen-off**: to be tested with the real app's foreground service.
- **Reconnection** after the trainer goes to sleep or out of range.
- Long session stability (only ~2 min rides so far).
- Grade granularity (how many distinct resistance steps the trainer actually renders).
- Channel `0x00` for commands: not needed, `0x05` works.

## Consequences for the app

1. Trainer layer = **FE-C over BLE first** (page 51 grade, page 25 power), FTMS kept as the
   standard path for other trainers (codecs already written and tested). No ANT+ dongle.
2. **Grade difficulty factor**: Zwift has a "trainer difficulty" setting that scales the sent
   grade (default believed to be 50 %; not verified). "Rude at 10 %" suggests the same option. This is a product decision for
   the user, not taken here.
3. Code to reuse: `app/src/main/java/app/pouifte/spike/ble/protocol/` (pure Kotlin,
   62 JVM tests). The Android plumbing in `BleSession.kt` is a spike and should be rewritten
   (foreground service, reconnection).
