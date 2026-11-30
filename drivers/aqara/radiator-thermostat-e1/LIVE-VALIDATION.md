# E1 live validation — 2026-11-30

Hub device 582, Dining Room TRV, Aqara E1 SRTS-A01. New driver code 2320, namespace velkovb, version 0.1.0. Original community driver code 2255 retained for rollback, original source also saved outside the package.

- Hubitat compiled the independent driver successfully.
- Initialize removed misleading thermostatOperatingState and windowsState; operatingStateSupport is unavailable. No synthetic heating/idle events.
- Direct targets 24 C and restored 25 C confirmed by received device reports at 08:53:25 and 08:53:33 (Europe/Sofia).
- Off confirmed by FCC0:0271=00 at 08:54:58; heat restored and reported at 08:55:20. E1 can delay responses past 20 seconds.
- Received settings show manual preset, built-in schedule off, window detection off, child lock unlocked. These settings were preserved rather than overwritten during configuration.
- Calibration true was reported at 08:37:13 before migration; calibration was not triggered as a test.
- webCoRE initially retained the old DeviceWrapper/driver and threw an old-driver error. Saving Done on the webCoRE parent refreshed its device cache. End-to-end test then succeeded: room target 24 C caused piston 196 to send target 26 C, reported by E1 at 08:58:35. Room target restored to 23 C, piston target restored to 25 C.
- Offline Groovy tests pass for protocol maps, heartbeat, signed/scaled values, C/F conversion, validation, endpoint/error filtering, readback-only state and removal of false operating state.

Not yet validated live: incoming E1 heartbeat with this new driver, full battery report, fresh window-open report, preset changes, child-lock/detection writes, away temperature write, calibration command, sensor enrollment, schedule programming or OTA. Last three advanced functions are not exposed by this preview. Device radio acknowledgments and setpoint reports do not independently prove radiator heat output or valve position.

The old driver's window-open mapping was reversed: correct Z2M mapping is 1=true, 0=false. An old/stale 'open' value is not evidence of a physically open window.

## Schedule programming (v0.2.0)

Read the original schedule, programmed a 20.5 °C test transition, verified device readback, and restored the original 21 °C transition with device readback. Schedule stayed disabled. Timed execution was outside this test.
