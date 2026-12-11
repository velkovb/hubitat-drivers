# Aqara Radiator Thermostat E1

Independent Hubitat driver for SRTS-A01 (`LUMI`, `lumi.airrtc.agl001`), namespace `velkovb`, version 0.2.1 preview.

## Protocol and behavior

Uses the Zigbee2MQTT/zigbee-herdsman-converters E1 definition and `lumi_trv` mappings, checked 2026-11-30:

- [Device definition](https://github.com/Koenkk/zigbee-herdsman-converters/blob/master/src/devices/lumi.ts)
- [Protocol converters and heartbeat decoding](https://github.com/Koenkk/zigbee-herdsman-converters/blob/master/src/lib/lumi.ts)
- [Device documentation](https://www.zigbee2mqtt.io/devices/SRTS-A01.html)

| Function | Zigbee address | Behavior |
| --- | --- | --- |
| Heating target | 0201:0012, int16 | 5–30 C; 0.5 C increments; rounded to nearest step |
| System mode | FCC0:0271, uint8 | 0 off, 1 heat; independent of preset |
| Preset | FCC0:0272, uint8 | 0 manual, 1 auto, 2 away; 3 setup, not a selectable preset |
| Window/valve detection | FCC0:0273/0274, uint8 | 0 off, 1 on |
| Child lock | FCC0:0277, uint8 | 0 unlocked, 1 locked |
| Away temperature | FCC0:0279, uint32 | -10–35 C, scaled by 100 |
| Window open | FCC0:027A | 1 true, 0 false; report-only |
| Calibrated | FCC0:027B | 1 true, 0 false |
| Calibrate | FCC0:0270, uint8 | write 1; explicit command only |
| Sensor selection status | FCC0:027E | 0 internal, 1 or 2 external |
| Schedule enabled | FCC0:027D, uint8 | 0 off, 1 on |
| Battery | FCC0:040A | reported percentage; never estimate from voltage |
| Battery voltage | 0001:0020 | decivolts |

FCC0 transactions include manufacturer code 0x115F and endpoint 1. Local temperature is report-only, including heartbeat tag 102; it is not polled. Heartbeat tag 103 is a separate `internalHeatingSetpoint`, because it can be frost/away temperature rather than the occupied heating target. Driver state changes come from received device reports/readbacks, never optimistic command echoes.

The `requestedHeatingSample` and `heartbeatHeatingSample` monitoring attributes carry a temperature in the hub scale, followed by `|` and the hub timestamp in Unix epoch milliseconds. The request sample records a setpoint command sent by the driver. The heartbeat sample records the valve's internal target from heartbeat tag 103. The reported occupied target remains available as `heatingSetpoint`.

The E1 exposes no verified live heating/valve position in the Z2M definition. `thermostatOperatingState` is intentionally unset and `operatingStateSupport` is `unavailable`. No fabricated idle/heating values or estimates. A broad Thermostat capability is retained for Hubitat integrations; fan/cooling/auto-mode commands do not operate the device. Use `setPreset('auto')` for the E1 preset.

## Initial release scope

Supported: heat/off, target temperature, all three presets, detection settings, child lock, away target, explicit calibration, schedule enable/disable, identify, heartbeat diagnostics and report parsing. Configure/initialize preserve device settings and never recalibrate the valve. Optional 15-minute polling reads supported settings only.

Not implemented in this preview: external sensor enrollment/temperature injection, and OTA initiation. Sensor status remains available. These require the vendor-specific packet formats, not a simple attribute write, and are not advertised as supported commands.

## Migration and validation

Keep the existing device ID to preserve app/piston references. Switch its driver, then run Initialize and Refresh. The driver clears the previous driver's misleading operating state, reversed `windowsState`, POPP `nextHeatingSetpoint`, and cooling setpoint. Historical events are retained. Built-in schedules/presets are not changed automatically; for webCoRE control use manual preset and the existing room thermostat logic.

Offline tests execute the real driver with Hubitat boundary stubs. They cover Z2M attribute mappings, frame routing, failed attributes, setpoint limits, Celsius/Fahrenheit conversion, heartbeat decoding, readback-only events and removal of fabricated operating state.

Live 2026-11-30: compiled and installed on dining E1; target 24 C and restored 25 C confirmed by device reports. Detailed final validation is recorded in LIVE-VALIDATION.md. Calibration, schedule changes and external sensor control are not automatically exercised.

License: MIT. This is an independent implementation of the protocol, not a copy of the community driver or Z2M code.

## Programming the onboard schedule

Use `readSchedule` to retrieve stored settings. Use `setScheduleSettings` with four transitions, for example `mon,fri|08:00,24|18:00,17|23:00,22|08:00,22`. Temperatures are Celsius. Transitions must be at least an hour apart and fit within 24 hours. The driver displays the device readback in `scheduleSettings`. Programming does not enable the schedule. Leave it disabled when webCoRE controls the radiator.
