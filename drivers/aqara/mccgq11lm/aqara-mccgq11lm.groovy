/*
 * Aqara Door and Window Sensor MCCGQ11LM
 * Protocol references: zigbee-herdsman-converters src/devices/lumi.ts and
 * src/lib/lumi.ts; ZHA magnet_aq2.py. Basic decoding follows the SJCGQ11LM driver.
 */

metadata {
    definition(name: 'Aqara MCCGQ11LM Door and Window Sensor', namespace: 'velkovb',
            author: 'Borislav Velkov', singleThreaded: true) {
        capability 'Sensor'
        capability 'ContactSensor'
        capability 'Battery'
        attribute 'batteryVoltage', 'number'
        attribute 'deviceTemperature', 'number'
        attribute 'powerOutageCount', 'number'
        attribute 'triggerCount', 'number'
        command 'identify'

        fingerprint profileId: '0104', endpointId: '01', deviceId: '5F01',
            inClusters: '0000,0003,FFFF,0006', outClusters: '0000,0004,FFFF',
            manufacturer: 'LUMI', model: 'lumi.sensor_magnet.aq2',
            deviceJoinName: 'Aqara Door and Window Sensor'
    }
    preferences {
        input name: 'logEnable', type: 'bool', title: 'Enable debug logging', defaultValue: false
    }
}

List<String> identify() {
    // The sensor only receives commands while awake. A short physical press wakes it.
    return zigbee.command(0x0003, 0x00, '0300')
}

void parse(String description) {
    if (logEnable) log.debug description

    // Hubitat can decode vendor strings as text and truncate them at an embedded NUL.
    // Read the original hex value, including any attribute appended to a model report.
    def report = description =~ /(?i)\bendpoint:\s*01,.*?\bcluster:\s*(0000|0006),.*?\battrId:\s*([0-9a-f]{4}),\s*encoding:\s*([0-9a-f]{2}),\s*command:\s*(0A|01),\s*value:\s*((?:[0-9a-f]{2})+)\s*$/
    if (!report.find()) return

    String cluster = report.group(1)
    String attribute = report.group(2).toUpperCase()
    String encoding = report.group(3)
    String command = report.group(4).toUpperCase()
    String value = report.group(5)

    if (cluster == '0006') {
        if (attribute == '0000' && encoding == '10' && value in ['00', '01']) {
            publish('contact', value == '00' ? 'closed' : 'open')
        }
        return
    }

    if (attribute == 'FF01' && encoding in ['41', '42']) {
        decodeBasicTelemetry(value)
    } else if (attribute == '0005' && encoding == '42' && command == '0A') {
        int nextAttribute = 2 + 2 * Integer.parseInt(value.substring(0, 2), 16)
        if (value.size() >= nextAttribute + 8 &&
                value.substring(nextAttribute, nextAttribute + 6).equalsIgnoreCase('01FF42')) {
            decodeBasicTelemetry(value.substring(nextAttribute + 6))
        }
    }
}

private void decodeBasicTelemetry(String hex) {
    List<Integer> bytes = hex.findAll(/../).collect { Integer.parseInt(it, 16) }
    if (bytes[0] == 0xFF) return
    // Some reports overstate the string length. Decode complete fields that arrived.
    int end = Math.min(1 + bytes[0], bytes.size())
    int offset = 1
    while (offset + 2 <= end) {
        int tag = bytes[offset++]
        int type = bytes[offset++]
        int width = fieldWidth(type, bytes, offset)
        if (width < 0 || offset + width > end) return

        if (tag == 1 && type == 0x21) {
            int millivolts = bytes[offset] | (bytes[offset + 1] << 8)
            if (millivolts > 0 && millivolts < 0xFFFF) {
                publish('batteryVoltage', millivolts, 'mV')
                int percent = Math.round((millivolts - 2850) * 100.0f / 150)
                publish('battery', Math.max(0, Math.min(100, percent)), '%')
            }
        } else if (tag == 3 && type == 0x28 && bytes[offset] != 0x80) {
            publish('deviceTemperature', (byte) bytes[offset].intValue(), '°C')
        } else if (tag == 5 && type == 0x21) {
            int count = bytes[offset] | (bytes[offset + 1] << 8)
            if (count > 0 && count != 0xFFFF) publish('powerOutageCount', count - 1)
        } else if (tag == 6 && type in 0x21..0x24) {
            // Some routers deliver spurious higher bytes on this counter.
            int count = bytes[offset] | (bytes[offset + 1] << 8)
            if (count > 0) publish('triggerCount', count - 1)
        }
        offset += width
    }
}

private static int fieldWidth(int type, List<Integer> bytes, int offset) {
    if (type == 0x00) return 0
    if (type == 0x10 || type == 0x30) return 1
    if (type == 0x31 || type == 0x38) return 2
    if (type == 0x39) return 4
    if (type == 0x3A) return 8
    if (type in 0x08..0x0F || type in 0x18..0x2F) return (type & 7) + 1
    if (type in [0x41, 0x42] && offset < bytes.size()) {
        return bytes[offset] == 0xFF ? 1 : bytes[offset] + 1
    }
    return -1
}

private void publish(String name, Object value, String unit = null) {
    if (device.currentValue(name)?.toString() == value.toString()) return
    Map event = [name: name, value: value]
    if (unit) event.unit = unit
    sendEvent(event)
}
