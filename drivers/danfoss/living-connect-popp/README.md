# Danfoss Living Connect and POPP thermostat fixes

This patch targets a locally installed revision of [Mark-C-uk's Hubitat driver](https://github.com/Mark-C-uk/Hubitat/blob/master/Danfoss%20Living%20Connect%20and%20POPP%20Radiator%20Thermostat). The upstream repository and driver file do not identify a redistribution license, so distribution consists of the patch. The current upstream file differs from the installed baseline.

- Preserve confirmed and queued targets when configuring the device.
- Handle missing or numeric-string targets and request the confirmed setpoint during wake-up when needed.
- Retain queued targets across incoming reports and log unsupported reports without throwing.

## Apply locally

Save the original installed driver as `driver.groovy` with LF line endings. Its Git blob hash must be `692b0d87c26b3d31fef205d37b6a137f238823b9`. Check with `git hash-object driver.groovy`.

Run `git apply --check --unidiff-zero /path/to/setpoint-fixes.patch`, then repeat without `--check`. The diff has zero context, so check the hash before applying it. Keep the original in Hubitat while testing a separately named copy on one valve.

## Validation

The patched source compiled on Hubitat and ran on one POPP valve (`0002:0115:A010`). Configure preserved the confirmed and queued 18°C targets. The valve accepted a queued 18.5°C target at its next wake-up and reported it back to Hubitat. The original Danfoss LC-13 hardware remains untested with this patch.

## Protocol references

- [Danfoss Living Connect Z quick guide](https://assets.danfoss.com/documents/latest/32128/AN116886406915en-010201.pdf#page=2)
- [POPP radiator valve technical manual](https://manuals.zwave.eu/backend/make.php?cert=ZC08-15090002&lang=EN&sku=POPE010101&type=mini)
