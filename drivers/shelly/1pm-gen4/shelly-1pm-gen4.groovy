import groovy.transform.Field

@Field static final int RELAY = 0x0006
@Field static final int METERING = 0x0702
@Field static final int INPUT_CONFIG = 0x0007
@Field static final long ENERGY_STALE_MS = 60_000L
@Field static final Map METRICS = [
    (0x0B04): [
        (0x050B): [name: 'power', unit: 'W', type: 0x29, multiplier: 0x0604, divisor: 0x0605, fallback: 100, precision: 3, invalid: 0x8000],
        (0x0505): [name: 'voltage', unit: 'V', type: 0x21, multiplier: 0x0600, divisor: 0x0601, fallback: 100, precision: 3, invalid: 0xFFFF],
        (0x0508): [name: 'amperage', unit: 'A', type: 0x21, multiplier: 0x0602, divisor: 0x0603, fallback: 100, precision: 3, invalid: 0xFFFF],
        (0x0300): [name: 'acFrequency', unit: 'Hz', type: 0x21, multiplier: 0x0400, divisor: 0x0401, fallback: 100, precision: 3, invalid: 0xFFFF]
    ],
    (0x0702): [
        (0x0000): [name: 'energy', unit: 'kWh', type: 0x25, multiplier: 0x0301, divisor: 0x0302, fallback: 1000000, precision: 6, invalid: 0xFFFFFFFFFFFFL],
        (0x0001): [name: 'producedEnergy', unit: 'kWh', type: 0x25, multiplier: 0x0301, divisor: 0x0302, fallback: 1000000, precision: 6, invalid: 0xFFFFFFFFFFFFL]
    ]
]

metadata {
    definition(name: 'Shelly 1PM Gen4 (Local Zigbee)', namespace: 'velkovb', author: 'velkovb') {
        capability 'Actuator'
        capability 'Switch'
        capability 'Configuration'
        capability 'Refresh'
        capability 'PowerMeter'
        capability 'EnergyMeter'
        capability 'VoltageMeasurement'
        capability 'CurrentMeter'
        attribute 'acFrequency', 'number'
        attribute 'producedEnergy', 'number'
        attribute 'inputAction', 'enum', ['off', 'on', 'toggle', 'single', 'double', 'triple', 'hold']
        attribute 'inputSwitchType', 'enum', ['toggle', 'momentary']
        command 'identify'
        command 'setInputSwitchType', [[name: 'Switch type', type: 'ENUM', constraints: ['toggle', 'momentary']]]
        fingerprint profileId: '0104', endpointId: '01', inClusters: '0000,0003,0004,0005,0006,0702,0B04',
            outClusters: '0019', manufacturer: 'Shelly', model: '1PM', deviceJoinName: 'Shelly 1PM Gen4'
        fingerprint profileId: '0104', endpointId: '01', inClusters: '0000,0003,0004,0005,0006,0702,0B04',
            manufacturer: 'Shelly', model: '1PM', deviceJoinName: 'Shelly 1PM Gen4'
    }
    preferences {
        input name: 'enableInput', type: 'bool', title: 'Configure physical switch input (endpoint 02)', defaultValue: false
    }
}

def on() {
    zigbee.on() + zigbee.readAttribute(RELAY, 0, [destEndpoint: 1], 200)
}

def off() {
    zigbee.off() + zigbee.readAttribute(RELAY, 0, [destEndpoint: 1], 200)
}
def identify() { zigbee.command(0x0003, 0x00, [destEndpoint: 1], 200, '0500') }

def setInputSwitchType(String type) {
    if (!settings.enableInput || !device.currentValue('inputSwitchType') || !(type in ['toggle', 'momentary'])) return
    zigbee.writeAttribute(INPUT_CONFIG, 0, 0x30, type == 'toggle' ? 0 : 1, [destEndpoint: 2], 200) +
        zigbee.readAttribute(INPUT_CONFIG, 0, [destEndpoint: 2], 200)
}

def configure() {
    unschedule('pollEnergyIfStale')
    runEvery1Minute('pollEnergyIfStale')
    List commands = zigbee.configureReporting(RELAY, 0, 0x10, 0, 300, null, [destEndpoint: 1], 200)
    METRICS.each { int cluster, Map attributes ->
        attributes.each { int attribute, Map metric ->
            commands += zigbee.configureReporting(cluster, attribute, metric.type, 10, 300, 1, [destEndpoint: 1], 200)
        }
    }
    state.bindInputOnReply = settings.enableInput == true
    if (state.bindInputOnReply) {
        commands += zigbee.readAttribute(INPUT_CONFIG, 0x0000, [destEndpoint: 2], 200)
    }
    commands + refresh()
}

def refresh() {
    List commands = zigbee.readAttribute(RELAY, 0, [destEndpoint: 1], 200)
    METRICS.each { int cluster, Map attributes ->
        List<Integer> scaling = attributes.values().collectMany { [it.multiplier, it.divisor] }.unique()
        if (cluster == METERING) scaling.add(0x0300)
        commands += zigbee.readAttribute(cluster, scaling, [destEndpoint: 1], 200)
        commands += zigbee.readAttribute(cluster, attributes.keySet().toList(), [destEndpoint: 1], 200)
    }
    commands
}

void pollEnergyIfStale() {
    if (device.currentValue('switch') != 'on' ||
        now() - (state.lastDeliveredEnergyAt ?: 0L) < ENERGY_STALE_MS) return

    List commands = zigbee.readAttribute(METERING, 0x0000, [destEndpoint: 1], 200)
    sendHubCommand(new hubitat.device.HubMultiAction(commands, hubitat.device.Protocol.ZIGBEE))
}

def parse(String description) {
    Map message = zigbee.parseDescriptionAsMap(description)
    if (!message) return

    Integer endpoint = hex(message.sourceEndpoint ?: message.endpoint)?.intValue()
    Integer cluster = message.clusterInt ?: hex(message.cluster ?: message.clusterId)?.intValue()
    if (endpoint == 2) {
        return handleInput(cluster, message)
    }
    if (endpoint != 1) return
    if (cluster == RELAY && hex(message.attrId) == 0) {
        Long value = hex(message.value)
        if (value in [0L, 1L]) publish('switch', value == 1L ? 'on' : 'off')
        return
    }

    Map metrics = METRICS[cluster]
    if (!metrics) return

    Map readings = [message, *(message.additionalAttrs ?: [])].collectEntries { Map attribute ->
        [(hex(attribute.attrId)?.intValue()): hex(attribute.value)]
    }
    Map factors = (state.meterFactors ?: [:]) as Map
    Map clusterFactors = (factors[cluster.toString()] ?: [:]) as Map
    Set factorIds = metrics.values().collectMany { [it.multiplier, it.divisor] } as Set
    if (cluster == METERING) factorIds.add(0x0300)
    factorIds.each { int id ->
        Long value = readings[id]
        if (value != null && (value > 0L || id == 0x0300)) clusterFactors[id.toString()] = value
    }
    factors[cluster.toString()] = clusterFactors
    state.meterFactors = factors
    if (cluster == METERING && (clusterFactors['768'] ?: 0) != 0) return

    metrics.each { int id, Map metric ->
        Long raw = readings[id]
        if (raw != null && raw != metric.invalid) {
            if (metric.type == 0x29 && raw > 0x7FFF) raw -= 0x10000
            Number multiplier = clusterFactors[metric.multiplier.toString()]
            Number divisor = clusterFactors[metric.divisor.toString()]
            BigDecimal scaled = multiplier && divisor ?
                (raw * multiplier).toBigDecimal() / divisor : raw.toBigDecimal() / metric.fallback
            if (cluster == METERING && id == 0x0000) state.lastDeliveredEnergyAt = now()
            publish(metric.name, scaled.setScale(metric.precision, java.math.RoundingMode.HALF_UP), metric.unit)
        }
    }
}

private void handleInput(Integer cluster, Map message) {
    if (cluster == INPUT_CONFIG && hex(message.attrId) == 0) {
        Long type = hex(message.value)
        if (type in [0L, 1L]) publish('inputSwitchType', type == 0L ? 'toggle' : 'momentary')
        if (type in [0L, 1L] && state.bindInputOnReply) {
            state.bindInputOnReply = false
            runIn(1, 'bindSwitchInput')
        }
        return
    }
    if (!message.isClusterSpecific) return
    Long command = hex(message.command)
    String action = cluster == RELAY ? [(0L): 'off', (1L): 'on', (2L): 'toggle'][command] : null
    if (cluster == 0x0005 && command == 5 && message.data?.size() >= 3) {
        Long scene = hex(message.data[2])
        action = [(1L): 'single', (2L): 'double', (3L): 'triple', (4L): 'hold', (5L): 'toggle', (11L): 'hold'][scene]
    }
    if (action) sendEvent(name: 'inputAction', value: action, isStateChange: true)
}

void bindSwitchInput() {
    String dni = device.deviceNetworkId
    String ieee = device.zigbeeId
    if (!settings.enableInput || !dni || !ieee) return
    List commands = [0x0006, 0x0005].collect { int cluster ->
        "zdo bind 0x${dni} 0x02 0x01 0x${Integer.toHexString(cluster).padLeft(4, '0')} {${ieee}} {}".toString()
    }
    sendHubCommand(new hubitat.device.HubMultiAction(commands, hubitat.device.Protocol.ZIGBEE))
}

private void publish(String name, Object value, String unit = null) {
    Object previous = device.currentValue(name)
    if (previous?.toString() == value.toString() ||
        (value instanceof Number && previous?.toString()?.isBigDecimal() && previous.toString().toBigDecimal() == value)) return
    Map event = [name: name, value: value]
    if (unit) event.unit = unit
    sendEvent(event)
}

private static Long hex(Object value) {
    String digits = value?.toString()
    digits ==~ /[0-9A-Fa-f]{1,12}/ ? Long.parseLong(digits, 16) : null
}
