# Shelly 1PM Gen4 (Local Zigbee)

Hubitat driver for the full-size Shelly 1PM Gen4, model S4SW-001P16EU, Zigbee fingerprint `Shelly / 1PM`.

## Installation

In Hubitat Package Manager, install **Shelly 1PM Gen4 (Local Zigbee)** from this repository, or use **Install → From a URL** with the [package manifest](https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/drivers/shelly/1pm-gen4/packageManifest.json). If you already installed the same driver manually, use HPM **Match Up** to adopt it.

Assign the driver to the existing paired device and run **Configure**. **Refresh** reads the relay and meter. **Identify** sends a five-second Zigbee Identify command. These three commands leave the relay state alone.

The driver reports switch state, watts, volts, amps, frequency, and delivered and produced energy. It reads the Zigbee scaling attributes and uses the community driver's divisors as fallbacks until a valid factor pair arrives. While the relay is on, it checks once a minute and reads delivered energy if it has received no valid energy reading in the past minute. Confirm the units on your firmware before using the readings for automations.

If a wall input is connected and your firmware exposes Zigbee endpoint 02, enable **Configure physical switch input**, save preferences, and run **Configure**. The driver probes that endpoint before binding it. **Set Input Switch Type** is available once the endpoint reports toggle or momentary mode. Watch `inputAction` for input changes and button gestures independently of the relay's `switch` attribute.

The offline fixtures cover bundled and signed measurements, scaling, invalid values, and input events. Run them with Groovy 2.4.

```sh
groovy test-driver.groovy shelly-1pm-gen4.groovy
```

## Validation

Preview **v0.1.0** was tested on a Hubitat C-8 (platform 2.5.3.149) with a full-size Shelly 1PM Gen4. Hubitat confirmed relay transitions after commands, read the device's meter scaling factors, and reported watts, amps, volts, and frequency. With a laptop charger drawing about 35 W, scheduled readback moved delivered energy from 0.001997 to 0.002795 kWh without pressing Refresh.

Identify, physical switch input in toggle or momentary mode, and produced energy under a bidirectional load are pending hardware validation. Meter accuracy has not been compared against an independent reference meter.

[Shelly cluster table](https://shelly-api-docs.shelly.cloud/gen2/Integrations/Zigbee/DeviceFeatures/) · [Zigbee2MQTT device definition](https://www.zigbee2mqtt.io/devices/S4SW-001P16EU.html)
