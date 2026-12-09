# Aqara Power Plug H2 EU (SP-P05E)

Preview v0.1.0 pairs the standard SP-P05E plug (`lumi.plug.aeu004`) directly to Hubitat over Zigbee.

## Features

- Relay on/off and switch-state reports from the plug
- Active power in watts and cumulative energy in kWh
- Status LED disabled, following the relay, or following its inverse
- Identify command to blink the LED for ten seconds

## Installation

In Aqara Home, scan the plug’s setup code and select Zigbee on the Switch Protocol screen. To start pairing, double-press the button, then press and hold it for five seconds. A flashing purple indicator shows that Zigbee pairing is active.

Install **Aqara Power Plug H2 EU (SP-P05E)** through Hubitat Package Manager. Add the [custom repository](https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/repository.json) in HPM settings or use **Install → From a URL** with the [package manifest](https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/drivers/aqara/h2-power-plug/packageManifest.json). On the paired device page, select the driver, save, and click **Configure**.

**Indicator On** and **Restore Indicator** set the LED to follow the relay. **Invert Indicator** makes it light when the relay is off. **Indicator Off** disables the status LED.

## Testing

Tested with one SP-P05E on Hubitat. The plug confirmed relay changes and LED settings, its physical LED was observed working, and Hubitat received nonzero watt readings under load. Cumulative energy initialized at zero. Accuracy against a reference meter, increases in the kWh total, and the Identify blink still need physical verification.

## Credits

This MIT-licensed driver was independently implemented with AI assistance and hardware testing. The [Zigbee2MQTT SP-P05E converter](https://github.com/Koenkk/zigbee-herdsman-converters/commit/cba7c0d9c5afd3eb68a21fe718629ddafa3c6c66), [device test report](https://github.com/Koenkk/zigbee2mqtt/issues/33865), and [Aqara product documentation](https://www.aqara.com/en/product/power-plug-h2-eu/) informed the Zigbee attributes and expected behavior.
