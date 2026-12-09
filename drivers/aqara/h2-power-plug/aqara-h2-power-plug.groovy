// SPDX-License-Identifier: MIT
import groovy.transform.Field

@Field static final int ZCL_BOOLEAN = 0x10
@Field static final int ZCL_UINT8 = 0x20
@Field static final int ZCL_UINT48 = 0x25
@Field static final int ZCL_INT16 = 0x29

@Field static final int ON_OFF = 0x0006
@Field static final int ELECTRICAL = 0x0B04
@Field static final int METERING = 0x0702
@Field static final int ACTIVE_POWER = 0x050B
@Field static final int ENERGY_TOTAL = 0x0000
@Field static final int METER_MULTIPLIER = 0x0301
@Field static final int METER_DIVISOR = 0x0302
@Field static final int AQARA = 0xFCC0
@Field static final int LED_INDICATOR = 0x0203
@Field static final int LED_INVERTED = 0x00F0
@Field static final Map AQARA_OPTIONS = [mfgCode: '0x115F', destEndpoint: 0x01]

metadata {
    definition(name: 'Aqara Power Plug H2 EU (SP-P05E)', namespace: 'velkovb', author: 'velkovb') {
        capability 'Switch'
        capability 'PowerMeter'
        capability 'EnergyMeter'
        capability 'Configuration'
        capability 'Refresh'
        attribute 'indicator', 'enum', ['on', 'off']
        attribute 'indicatorInverted', 'enum', ['on', 'off']
        command 'indicatorOn'
        command 'indicatorOff'
        command 'invertIndicator'
        command 'restoreIndicator'
        command 'identify'

        fingerprint profileId: '0104', endpointId: '01', manufacturer: 'Aqara',
            model: 'lumi.plug.aeu004', deviceJoinName: 'Aqara Power Plug H2 EU'
    }
}

def installed() {
    configure()
}

def configure() {
    zigbee.configureReporting(ON_OFF, 0x0000, ZCL_BOOLEAN, 0, 3600, null) +
        zigbee.configureReporting(ELECTRICAL, ACTIVE_POWER, ZCL_INT16, 10, 300, 5) +
        zigbee.configureReporting(METERING, ENERGY_TOTAL, ZCL_UINT48, 10, 300, 1) +
        refresh()
}

def refresh() {
    zigbee.readAttribute(ON_OFF, 0x0000) +
        zigbee.readAttribute(ELECTRICAL, ACTIVE_POWER) +
        zigbee.readAttribute(METERING, [METER_MULTIPLIER, METER_DIVISOR, ENERGY_TOTAL]) +
        zigbee.readAttribute(AQARA, [LED_INDICATOR, LED_INVERTED], AQARA_OPTIONS)
}

def indicatorOn() {
    restoreIndicator()
}

def indicatorOff() {
    writeIndicator(LED_INDICATOR, ZCL_BOOLEAN, 0)
}

def invertIndicator() {
    setIndicatorMode(1)
}

def restoreIndicator() {
    setIndicatorMode(0)
}

def identify() {
    // Identify for ten seconds without addressing the relay cluster.
    zigbee.command(0x0003, 0x00, '0A', '00')
}

private List<String> setIndicatorMode(int inverted) {
    zigbee.writeAttribute(AQARA, LED_INVERTED, ZCL_UINT8, inverted, AQARA_OPTIONS, 250) +
        writeIndicator(LED_INDICATOR, ZCL_BOOLEAN, 1) +
        zigbee.readAttribute(AQARA, LED_INVERTED, AQARA_OPTIONS)
}

private List<String> writeIndicator(int attribute, int dataType, int value) {
    zigbee.writeAttribute(AQARA, attribute, dataType, value, AQARA_OPTIONS, 250) +
        zigbee.readAttribute(AQARA, attribute, AQARA_OPTIONS)
}

def on() {
    zigbee.on()
}

def off() {
    zigbee.off()
}

void parse(String description) {
    if (!description.startsWith('read attr -')) return

    Map report = zigbee.parseDescriptionAsMap(description)
    if (report.endpoint != '01') return

    boolean energyChanged = parseAttribute(report.cluster, report)
    for (Map attribute in (report.additionalAttrs ?: [])) {
        if (parseAttribute(report.cluster, attribute)) energyChanged = true
    }
    if (energyChanged && state.energyRaw != null) {
        long multiplier = (state.meterMultiplier ?: 1L) as long
        long divisor = (state.meterDivisor ?: 1000L) as long
        BigDecimal energy = (state.energyRaw as BigDecimal) * multiplier / divisor
        sendEvent(name: 'energy', value: energy, unit: 'kWh')
    }
}

private boolean parseAttribute(String cluster, Map attribute) {
    String value = attribute.value
    if (!value || !(value ==~ /[0-9A-Fa-f]{1,12}/)) return false
    long raw = Long.parseLong(value, 16)

    if (cluster == '0006' && attribute.attrId == '0000' && raw in [0L, 1L]) {
        sendEvent(name: 'switch', value: raw == 1L ? 'on' : 'off')
    } else if (cluster == '0B04' && attribute.attrId == '050B' && raw <= 0x7FFF) {
        // The SP-P05E reports active power directly in watts.
        sendEvent(name: 'power', value: raw, unit: 'W')
    } else if (cluster == 'FCC0' && raw in [0L, 1L]) {
        String indicatorState = raw == 1L ? 'on' : 'off'
        if (attribute.attrId == '0203') sendEvent(name: 'indicator', value: indicatorState)
        if (attribute.attrId == '00F0') sendEvent(name: 'indicatorInverted', value: indicatorState)
    } else if (cluster == '0702') {
        switch (attribute.attrId) {
            case '0000':
                if (raw >= 0xFFFFFFFFFFFFL) return false
                state.energyRaw = raw
                return true
            case '0301':
                if (raw < 1L || raw >= 0xFFFFFFL) return false
                state.meterMultiplier = raw
                return true
            case '0302':
                if (raw < 1L || raw >= 0xFFFFFFL) return false
                state.meterDivisor = raw
                return true
        }
    }
    return false
}
