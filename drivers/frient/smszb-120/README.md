# frient SMSZB-120 Smoke Alarm

Preview driver for the frient Intelligent Smoke Alarm (SMSZB-120) on Hubitat Elevation.

- Publishes Hubitat's standard smoke, battery and temperature states.
- Shows the physical network test, low-battery and fault flags, raw reliability code, battery voltage and IAS reporting flags. Battery percentage is estimated from 2.5–3.0 V.
- Provides timed remote siren start and stop. A remote siren command is independent of the smoke state. The device's own maximum duration still applies.
- Delegates firmware updates to Hubitat's Zigbee OTA service.

For a trial, save the Groovy source in **Drivers Code**, change the paired device's **Type** to **frient SMSZB-120 Smoke Alarm**, save, and run **Configure**. **Refresh** requests current readings, which may arrive after the sleepy device wakes. To roll back, select Hubitat's **frient Smoke/Heat Alarm**, save, and run **Configure**.

On one Hubitat installation, battery voltage, temperature, fault and reporting flags, physical test start, and the 10-second test-status fallback were verified. Smoke detection, notification delivery, and remote siren operation still require validation. An expired test status is recorded separately from a device-reported clear. Before using the driver for notifications, verify the physical network test from the installed location (hold the test button for 6.5 seconds and look for the testStatus transition in Events). Verify smoke detection and clearance and any configured Hubitat notifications separately. The alarm's local detection and siren operate independently of Hubitat.

Protocol reference: [Develco SMSZB-120 technical manual](https://keyfree.no/wp-content/uploads/2023/09/Optiskbrannalarm-smszb-120-technical-manual-Develco.pdf) and [Zigbee2MQTT SMSZB-120 implementation](https://github.com/Koenkk/zigbee-herdsman-converters/blob/master/src/devices/develco.ts). The Hubitat community also has an [earlier experimental driver](https://community.hubitat.com/t/zigbee-frient-intelligent-smoke-sensor-driver/66997).
