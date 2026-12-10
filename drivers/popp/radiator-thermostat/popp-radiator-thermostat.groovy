// SPDX-License-Identifier: MIT
import groovy.transform.Field
import hubitat.zwave.Command
import hubitat.zwave.commands.batteryv1.BatteryReport
import hubitat.zwave.commands.multicmdv1.MultiCmdEncap
import hubitat.zwave.commands.sensormultilevelv1.SensorMultilevelReport
import hubitat.zwave.commands.thermostatsetpointv1.ThermostatSetpointReport
import hubitat.zwave.commands.wakeupv2.WakeUpIntervalReport
import hubitat.zwave.commands.wakeupv2.WakeUpNotification

@Field static final Map COMMAND_VERSIONS = [0x31: 5, 0x43: 2, 0x80: 1, 0x84: 2, 0x8F: 1]
@Field static final long BATTERY_CHECK_MS = 7L * 24 * 60 * 60 * 1000

metadata {
    definition(name: 'POPP Radiator Thermostat', namespace: 'velkovb', author: 'velkovb') {
        capability 'Actuator'
        capability 'Sensor'
        capability 'Thermostat'
        capability 'TemperatureMeasurement'
        capability 'Battery'
        capability 'Configuration'
        capability 'Refresh'
        attribute 'nextHeatingSetpoint', 'number'
        attribute 'lastseen', 'string'
        attribute 'lastRunningMode', 'string'

        fingerprint type: '0804', mfr: '0002', prod: '0115', model: 'A010',
            deviceJoinName: 'POPP Radiator Thermostat'
    }

    preferences {
        input 'wakeUpIntervalInMins', 'number', title: 'Wake-up interval in minutes (optional)',
            range: '5..30', required: false
        input 'quickOnTemperature', 'number', title: 'Heat shortcut temperature in hub units', required: false
        input 'quickOffTemperature', 'number', title: 'Off shortcut temperature in hub units', required: false
        input 'logEnable', 'bool', title: 'Enable debug logging', defaultValue: false
    }
}

void installed() {
    state.requestedWakeInterval = 300
    configure()
}

void updated() {
    Integer interval = settings.wakeUpIntervalInMins == null ? null : settings.wakeUpIntervalInMins as Integer
    if (interval in 5..30 && interval != state.configuredWakePreference) state.requestedWakeInterval = interval * 60
    configure()
}

void configure() {
    state.configuredWakePreference = settings.wakeUpIntervalInMins == null ? null : settings.wakeUpIntervalInMins as Integer
    sendEvent(name: 'supportedThermostatModes', value: groovy.json.JsonOutput.toJson(['off', 'heat']))
    sendEvent(name: 'supportedThermostatFanModes', value: groovy.json.JsonOutput.toJson(['off']))
    sendEvent(name: 'thermostatFanMode', value: 'off')
    sendEvent(name: 'minHeatingSetpoint', value: toHubUnits(4G), unit: getTemperatureScale())
    sendEvent(name: 'maxHeatingSetpoint', value: toHubUnits(28G), unit: getTemperatureScale())
    refresh()
}

void refresh() {
    state.refreshRequested = true
}

def parse(String description) {
    Command command = zwave.parse(description, COMMAND_VERSIONS)
    if (settings.logEnable) log.debug "Z-Wave input: ${command ?: description}"
    if (command) return handle(command)
    return null
}

def handle(MultiCmdEncap report) {
    def reply = null
    for (Command command in report.encapsulatedCommands(COMMAND_VERSIONS)) {
        def result = handle(command)
        if (result != null) reply = result
    }
    return reply
}

def handle(WakeUpNotification report) {
    long timestamp = now()
    int interval = (state.wakeIntervalSeconds ?: (settings.wakeUpIntervalInMins ?: 5) * 60) as int
    TimeZone zone = location.timeZone ?: TimeZone.getDefault()
    String seen = new Date(timestamp).format('dd-MM-yy HH:mm', zone)
    String next = new Date(timestamp + interval * 1000L).format('HH:mm', zone)
    sendEvent(name: 'lastseen', value: "${seen} Next Expected ${next}")

    List<String> commands = []
    BigDecimal target = asTemperature(state.pendingCelsius)
    if (target != null) {
        commands << zwave.thermostatSetpointV1.thermostatSetpointSet(
            setpointType: 1, scale: 0, precision: 1, scaledValue: target).format()
    }

    boolean refreshRequested = state.refreshRequested == true
    if (target != null || refreshRequested || device.currentValue('heatingSetpoint') == null) {
        commands << zwave.thermostatSetpointV1.thermostatSetpointGet(setpointType: 1).format()
    }
    if (refreshRequested || timestamp - ((state.lastBatteryRequest ?: 0L) as long) >= BATTERY_CHECK_MS) {
        commands << zwave.batteryV1.batteryGet().format()
        state.lastBatteryRequest = timestamp
    }
    if (state.requestedWakeInterval != null) {
        commands << zwave.wakeUpV2.wakeUpIntervalSet(
            seconds: state.requestedWakeInterval as int, nodeid: zwaveHubNodeId).format()
        state.remove('requestedWakeInterval')
    }
    if (refreshRequested || state.wakeIntervalSeconds == null) {
        commands << zwave.wakeUpV2.wakeUpIntervalGet().format()
    }
    state.refreshRequested = false
    commands << zwave.wakeUpV2.wakeUpNoMoreInformation().format()
    if (settings.logEnable) log.debug "Wake-up reply: ${commands}"
    return response(delayBetween(commands, 500))
}

void handle(WakeUpIntervalReport report) {
    if (report.seconds > 0) state.wakeIntervalSeconds = report.seconds
}

void handle(ThermostatSetpointReport report) {
    int scale = report.scale
    BigDecimal reported = report.scaledValue
    if (settings.logEnable) log.debug "Setpoint report type ${report.setpointType}, scale ${scale}: ${reported}"
    if (report.setpointType != 1 || (scale != 0 && scale != 1)) return
    BigDecimal received = normalizeCelsius(reported, scale == 1)
    BigDecimal pending = asTemperature(state.pendingCelsius)
    if (pending == received) {
        state.remove('pendingCelsius')
        pending = null
    }
    BigDecimal value = toHubUnits(received)
    String unit = getTemperatureScale()
    sendEvent(name: 'heatingSetpoint', value: value, unit: unit)
    sendEvent(name: 'thermostatSetpoint', value: value, unit: unit)
    if (pending == null) sendEvent(name: 'nextHeatingSetpoint', value: value, unit: unit)
    boolean off = received <= shortcutCelsius(false)
    sendEvent(name: 'thermostatMode', value: off ? 'off' : 'heat')
    if (!off) sendEvent(name: 'lastRunningMode', value: 'heat')
    updateOperatingState(value, asTemperature(device.currentValue('temperature')), off)
}

void handle(SensorMultilevelReport report) {
    int scale = report.scale
    if (report.sensorType != 1 || (scale != 0 && scale != 1)) return
    BigDecimal temperature = report.scaledSensorValue as BigDecimal
    boolean fahrenheit = getTemperatureScale() == 'F'
    if (fahrenheit && scale == 0) temperature = temperature * 9 / 5 + 32
    if (!fahrenheit && scale == 1) temperature = (temperature - 32) * 5 / 9
    temperature = temperature.setScale(2, java.math.RoundingMode.HALF_UP)
    sendEvent(name: 'temperature', value: temperature, unit: getTemperatureScale())
    updateOperatingState(asTemperature(device.currentValue('heatingSetpoint')), temperature,
        device.currentValue('thermostatMode') == 'off')
}

void handle(BatteryReport report) {
    int level = report.batteryLevel
    if (level == 255) level = 1
    if (level in 0..100) sendEvent(name: 'battery', value: level, unit: '%')
}

def handle(Command report) {
    if (settings.logEnable) log.debug "Unhandled Z-Wave report: ${report}"
    return null
}

void setHeatingSetpoint(BigDecimal degrees) {
    queueSetpoint(normalizeCelsius(degrees, getTemperatureScale() == 'F'))
}

void heat() { queueSetpoint(shortcutCelsius(true)) }
void off() { queueSetpoint(shortcutCelsius(false)) }
void auto() { heat() }
void cool() {}
void emergencyHeat() { heat() }
void setCoolingSetpoint(BigDecimal degrees) {}
void fanOn() {}
void fanAuto() {}
void fanCirculate() {}
void setThermostatFanMode(String mode) {}

void setThermostatMode(String mode) {
    if (mode == 'heat') heat()
    if (mode == 'off') off()
}

private void queueSetpoint(BigDecimal celsius) {
    if (celsius < 4 || celsius > 28) {
        log.warn "POPP heating target must be within 4–28 °C (${celsius} °C requested)"
        return
    }
    BigDecimal current = asTemperature(device.currentValue('heatingSetpoint'))
    if (state.pendingCelsius == null && current != null &&
        normalizeCelsius(current, getTemperatureScale() == 'F') == celsius) return
    state.pendingCelsius = celsius
    sendEvent(name: 'nextHeatingSetpoint', value: toHubUnits(celsius), unit: getTemperatureScale())
}

private BigDecimal shortcutCelsius(boolean heat) {
    BigDecimal value = asTemperature(heat ? settings.quickOnTemperature : settings.quickOffTemperature)
    return value == null ? (heat ? 21G : 4G) : normalizeCelsius(value, getTemperatureScale() == 'F')
}

private BigDecimal normalizeCelsius(BigDecimal temperature, boolean fahrenheit) {
    BigDecimal celsius = fahrenheit ? (temperature - 32) * 5 / 9 : temperature
    return celsius.setScale(1, java.math.RoundingMode.HALF_UP)
}

private BigDecimal toHubUnits(BigDecimal celsius) {
    BigDecimal value = getTemperatureScale() == 'F' ? celsius * 9 / 5 + 32 : celsius
    return value.setScale(1, java.math.RoundingMode.HALF_UP)
}

private BigDecimal asTemperature(value) {
    String text = value?.toString()
    return text?.isBigDecimal() ? text.toBigDecimal() : null
}

private void updateOperatingState(BigDecimal target, BigDecimal temperature, boolean off) {
    if (off || (target != null && temperature != null)) {
        sendEvent(name: 'thermostatOperatingState', value: !off && temperature < target ? 'heating' : 'idle')
    }
}
