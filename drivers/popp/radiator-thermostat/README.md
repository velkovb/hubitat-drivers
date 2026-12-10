# POPP Radiator Thermostat

This local Z-Wave driver supports the POPP radiator valve with fingerprint `0002:0115:A010`. Hubitat may display Danfoss as the manufacturer. The driver requires a POPP model that reports room temperature.

- Set heating targets in Hubitat. The driver queues them until the valve wakes, and publishes the actual target when the valve reports it back.
- Read measured room temperature, battery level, and the reported wake-up interval.
- Use the Heat and Off shortcuts to queue 21°C and 4°C by default. The Off shortcut requests the frost-protection setpoint. Hubitat estimates heating activity by comparing measured temperature with the confirmed target.

## Installation

Install **POPP Radiator Thermostat** from the [HPM repository](https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/repository.json), or use **Install → From a URL** with the [package manifest](https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/drivers/popp/radiator-thermostat/packageManifest.json).

For an existing paired valve, select **POPP Radiator Thermostat** as its driver, save, and click **Configure**. Configure queues reads for the next wake-up. A short press of the valve’s center button can wake it. If you have a change queued in the previous driver, wait for the valve to report it or reissue the target after migrating.

## References

This is an original MIT-licensed implementation for Hubitat. The [POPP valve manual](https://manuals.zwave.eu/backend/make.php?cert=ZC08-15090002&lang=EN&sku=POPE010101&type=mini) and [Hubitat Z-Wave driver guide](https://docs2.hubitat.com/en/developer/driver/building-a-zwave-driver) document the device behavior and driver APIs.

Preview v0.1.0 was validated on one POPP valve and a Hubitat C-8 using Z-Wave JS. The hub received the valve’s temperature, battery and setpoint reports and confirmed a queued heating target after a wake-up.
