# Shelly 1PM Gen4 (Local Zigbee)

Hubitat driver for the full-size Shelly 1PM Gen4, model S4SW-001P16EU, Zigbee fingerprint `Shelly / 1PM`.

Assign the driver to the paired device, then run **Configure**. **Refresh** reads the relay and meter. **Identify** sends a five-second Zigbee Identify command. Configure, Refresh, and Identify contain no relay on/off commands.

The driver reports switch state, watts, volts, amps, frequency, and delivered and produced energy. It reads the Zigbee scaling attributes and uses the community driver's divisors as fallbacks until a valid factor pair arrives. While the relay is on, it checks once a minute and reads delivered energy if it has received no valid energy reading in the past minute. Confirm the units on your firmware before using the readings for automations.

If a wall input is connected and your firmware exposes Zigbee endpoint 02, enable **Configure physical switch input**, save preferences, and run **Configure**. The driver probes that endpoint before binding it. **Set Input Switch Type** is available once the endpoint reports toggle or momentary mode. Watch `inputAction` for input changes and button gestures independently of the relay's `switch` attribute.

The offline fixtures cover bundled and signed measurements, scaling, invalid values, and input events. Run them with Groovy 2.4.

```sh
groovy test-driver.groovy shelly-1pm-gen4.groovy
```

Hardware validation is pending. With an unloaded relay, verify the state read, on/off feedback, Identify, voltage, and frequency. With a known load, compare watts and amps against a meter and watch cumulative kWh advance without pressing Refresh. If testing a wall input, check both toggle and momentary modes.

[Shelly cluster table](https://shelly-api-docs.shelly.cloud/gen2/Integrations/Zigbee/DeviceFeatures/) · [Zigbee2MQTT device definition](https://www.zigbee2mqtt.io/devices/S4SW-001P16EU.html)
