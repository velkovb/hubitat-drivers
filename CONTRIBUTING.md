# Contributing to Hubitat Drivers

Use GitHub Issues for device reports and pull requests for proposed changes. For a fix to a driver maintained elsewhere, check its upstream contribution instructions first and link any related upstream issue or PR.

## Report a problem

Include the exact device model, protocol, device firmware, driver version, Hubitat hub model, and platform version. Describe the steps, what you expected, and what happened. When relevant, include the Zigbee manufacturer and model fingerprint or the Z-Wave fingerprint, plus a short excerpt of the relevant reports or logs.

Redact IP and hardware addresses, tokens, credentials, device names, and other identifying details before posting. Include enough of the frame to reproduce the behavior, such as the endpoint, cluster, attribute, and payload.

## Prepare a change

- Branch from `main` and keep each pull request focused on one driver or one shared change.
- Put new drivers under `drivers/<manufacturer>/<device>/`. Include the Groovy source and a README with the supported models, pairing and configuration steps, validated features, and known limitations.
- Keep existing capabilities, attributes, preferences, and driver identity compatible where practical. Explain any intentional behavior change or migration in the PR and driver README.
- Use manufacturer documentation and device reports to verify protocol behavior. Link relevant Zigbee2MQTT converters, Home Assistant ZHA quirks, or other references when they informed the implementation.
- Credit sources in [Third-party notices](THIRD_PARTY_NOTICES.md) where applicable. When incorporating upstream code, verify its license and retain the required notices and headers.

## Test and open a PR

Run the driver's existing fixtures where available. Add a focused fixture when a parsing or configuration regression needs one. Some drivers have a `test-driver.groovy` script. Follow the individual script or README for its arguments and Groovy version.

Test on a noncritical device when hardware is available. For switching and metering changes, verify that reported state follows the physical device, and compare live watts and accumulated energy against a known load. Check an existing paired device after a driver change when the change affects setup or reporting.

Target `main`. Describe the problem, the change, and the test results. Say which checks ran in fixtures and which ran on hardware, with device and hub versions where known. Use a draft PR if important hardware checks are pending. Keep fixture data and logs redacted.

## HPM releases

When preparing a release, update the driver's `packageManifest.json` with the release version, date, and notes. Preserve the existing HPM driver ID, name, and namespace unless an intentional migration is documented. For a new package, add its manifest to [the HPM repository index](repository.json). Verify that the manifest points to the exact driver source, documentation, and license intended for release.

A driver under review can stay out of the HPM index until it is ready to publish.
