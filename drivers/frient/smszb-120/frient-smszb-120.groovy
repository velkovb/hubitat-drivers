/* SPDX-License-Identifier: MIT */

metadata {
    definition(name: 'frient SMSZB-120 Smoke Alarm', namespace: 'velkovb', author: 'velkovb') {
        capability 'SmokeDetector'
        capability 'Sensor'
        capability 'Battery'
        capability 'TemperatureMeasurement'
        capability 'Configuration'
        capability 'Refresh'

        attribute 'batteryVoltage', 'number'
        attribute 'batteryLow', 'enum', ['normal', 'low']
        attribute 'testStatus', 'enum', ['idle', 'testing']
        attribute 'fault', 'enum', ['clear', 'fault']
        attribute 'reliabilityCode', 'number'
        attribute 'supervisionReports', 'enum', ['disabled', 'enabled']
        attribute 'restoreReports', 'enum', ['disabled', 'enabled']

        command 'soundSiren', [[name: 'Duration (seconds)*', type: 'NUMBER']]
        command 'stopSiren'
        command 'updateFirmware'

        fingerprint profileId: '0104', deviceId: '0402',
            inClusters: '0000,0001,0003,000F,0020,0500,0502',
            outClusters: '000A,0019', manufacturer: 'frient A/S',
            model: 'SMSZB-120', deviceJoinName: 'frient Smoke Alarm'
    }
}

List<String> configure() {
    Map alarm = [destEndpoint: 0x23]
    Map temperature = [destEndpoint: 0x26]
    List<String> bindings = [[0x23, 0x0001], [0x23, 0x000F], [0x26, 0x0402]].collectMany { ep, cluster ->
        [String.format('zdo bind 0x%s 0x%02X 0x01 0x%04X {%s} {}',
            device.deviceNetworkId, ep, cluster, device.zigbeeId), 'delay 250']
    }
    return zigbee.enrollResponse() + bindings +
        zigbee.configureReporting(0x0001, 0x0020, 0x20, 300, 3600, 1, alarm, 250) +
        zigbee.configureReporting(0x0402, 0x0000, 0x29, 60, 600, 10, temperature, 250) +
        refresh()
}

List<String> refresh() {
    // Recover a stale test state carried over from an older driver version.
    if (device.currentValue('testStatus') == 'testing') {
        runIn(10, 'expireTestStatus', [overwrite: true])
    }
    Map alarm = [destEndpoint: 0x23]
    return zigbee.readAttribute(0x0500, 0x0002, alarm, 250) +
        zigbee.readAttribute(0x0001, 0x0020, alarm, 250) +
        zigbee.readAttribute(0x000F, [0x0067, 0x006F], alarm, 250) +
        zigbee.readAttribute(0x0402, 0x0000, [destEndpoint: 0x26], 250)
}

List<String> updateFirmware() {
    return zigbee.updateFirmware()
}

List<String> soundSiren(BigDecimal duration) {
    if (duration == null || duration < 1 || duration > 240 || duration.stripTrailingZeros().scale() > 0) {
        log.warn 'Siren duration must be a whole number from 1 to 240 seconds.'
        return []
    }
    // SMSZB-120 puts the warning mode in the low nibble and level in the high bits.
    return warning(0xC1, duration.intValue())
}

List<String> stopSiren() {
    return warning(0, 0)
}

private List<String> warning(int mode, int duration) {
    String payload = String.format('%02X%02X%02X0000', mode, duration & 0xFF, duration >> 8)
    return zigbee.command(0x0502, 0x00, [destEndpoint: 0x23], 250, payload)
}

def parse(String description) {
    if (description?.startsWith('enroll request')) {
        return zigbee.enrollResponse().collect { new hubitat.device.HubAction(it) }
    }
    if (description?.startsWith('zone status')) {
        def match = description =~ /^zone status\s+0x([0-9A-Fa-f]{4})(?:\s|$)/
        if (match.find()) reportZoneStatus(Integer.parseInt(match.group(1), 16))
        return null
    }
    if (!description?.startsWith('read attr -')) return null

    Map report = zigbee.parseDescriptionAsMap(description)
    if (!report) return null

    reportAttribute(report)
    report.additionalAttrs?.each { Map attribute ->
        reportAttribute([clusterInt: report.clusterInt] + attribute)
    }
    return null
}

private void reportZoneStatus(int status) {
    // The test flag is independent of Alarm 1, including when both bits are set.
    sendEvent(name: 'smoke', value: (status & 0x01) ? 'detected' : 'clear')
    sendEvent(name: 'batteryLow', value: (status & 0x08) ? 'low' : 'normal')
    sendEvent(name: 'supervisionReports', value: (status & 0x10) ? 'enabled' : 'disabled')
    sendEvent(name: 'restoreReports', value: (status & 0x20) ? 'enabled' : 'disabled')
    if (status & 0x100) {
        sendEvent(name: 'testStatus', value: 'testing')
        scheduleTestExpiry()
    } else {
        unschedule('expireTestStatus')
        sendEvent(name: 'testStatus', value: 'idle')
    }
}

// The device normally sends test-clear after two seconds. Expire the display
// state if that report is missed, without synthesizing a smoke event.
private void scheduleTestExpiry() {
    runIn(10, 'expireTestStatus', [overwrite: true])
}

void expireTestStatus() {
    if (device.currentValue('testStatus') == 'testing') {
        sendEvent(name: 'testStatus', value: 'idle', descriptionText: 'Test status expired without a clear report')
    }
}

private void reportAttribute(Map report) {
    String raw = report.value
    if (!raw || !(raw ==~ /[0-9A-Fa-f]{2,4}/)) return
    int value = Integer.parseInt(raw, 16)

    switch (report.clusterInt) {
        case 0x0500:
            if (report.attrInt == 0x0002 && raw.length() == 4 && value != 0xFFFF) {
                reportZoneStatus(value)
            }
            break
        case 0x0001:
            if (report.attrInt == 0x0020 && raw.length() == 2 && value > 0 && value < 0xFF) {
                int millivolts = value * 100
                int percent = Math.round((millivolts - 2500) / 5.0d) as int
                sendEvent(name: 'batteryVoltage', value: millivolts, unit: 'mV')
                sendEvent(name: 'battery', value: Math.max(0, Math.min(100, percent)), unit: '%')
            }
            break
        case 0x0402:
            if (report.attrInt == 0x0000 && raw.length() == 4 && value <= 5000) {
                BigDecimal celsius = value / 100.0
                String scale = getTemperatureScale()
                BigDecimal temperature = scale == 'F' ? celsius * 1.8 + 32 : celsius
                sendEvent(name: 'temperature', value: temperature, unit: "°${scale}")
            }
            break
        case 0x000F:
            if (report.attrInt == 0x0067 && value < 0xFF) {
                sendEvent(name: 'reliabilityCode', value: value)
            }
            if (report.attrInt == 0x006F && value <= 0x0F) {
                sendEvent(name: 'fault', value: (value & 0x02) ? 'fault' : 'clear')
            }
            break
    }
}
