/*
 * Aqara Radiator Thermostat E1 (SRTS-A01), v0.2.1
 * Copyright 2026 Borislav Velkov. SPDX-License-Identifier: MIT
 * Independent implementation. Protocol reference: zigbee-herdsman-converters
 * src/devices/lumi.ts (SRTS-A01), src/lib/lumi.ts (lumi_trv and trv heartbeat).
 */
import groovy.transform.Field

@Field static final String VERSION = '0.2.1'
@Field static final Map OPTIONS = [
    preset:[attr:0x0272, values:[manual:0, auto:1, away:2]],
    windowDetection:[attr:0x0273, values:[off:0, on:1]],
    valveDetection:[attr:0x0274, values:[off:0, on:1]],
    childLock:[attr:0x0277, values:[unlocked:0, locked:1]],
    scheduleEnabled:[attr:0x027D, values:[off:0, on:1]]
]
metadata {
    definition(name:'Aqara Radiator Thermostat E1', namespace:'velkovb', author:'Borislav Velkov', singleThreaded:true,
        importUrl:'https://raw.githubusercontent.com/velkovb/hubitat-drivers/main/drivers/aqara/radiator-thermostat-e1/aqara-e1.groovy') {
        capability 'Actuator'
        capability 'Configuration'
        capability 'Initialize'
        capability 'Refresh'
        capability 'Battery'
        capability 'TemperatureMeasurement'
        capability 'Thermostat'
        attribute 'driverVersion', 'string'
        attribute 'firmwareVersion', 'string'
        attribute 'lastSeen', 'string'
        attribute 'operatingStateSupport', 'string'
        attribute 'setup', 'string'
        attribute 'calibrated', 'string'
        attribute 'windowOpen', 'string'
        attribute 'valveAlarm', 'string'
        attribute 'sensor', 'string'
        attribute 'batteryVoltage', 'number'
        attribute 'deviceTemperature', 'number'
        attribute 'powerOutageCount', 'number'
        attribute 'internalHeatingSetpoint', 'number'
        attribute 'heartbeatHeatingSample', 'string'
        attribute 'requestedHeatingSample', 'string'
        attribute 'awayPresetTemperature', 'number'
        OPTIONS.each { key,spec -> attribute key,'string' }
        command 'setPreset', [[name:'Preset',type:'ENUM',constraints:['manual','auto','away']]]
        command 'setWindowDetection', [[name:'Detection',type:'ENUM',constraints:['off','on']]]
        command 'setValveDetection', [[name:'Detection',type:'ENUM',constraints:['off','on']]]
        command 'setChildLock', [[name:'Lock',type:'ENUM',constraints:['unlocked','locked']]]
        command 'setScheduleEnabled', [[name:'Schedule',type:'ENUM',constraints:['off','on']]]
        command 'setAwayPresetTemperature', [[name:'Temperature (C, -10 to 35)',type:'NUMBER']]
        command 'calibrate'
        command 'identify'
        attribute 'scheduleSettings', 'string'
        command 'readSchedule'
        command 'setScheduleSettings', [[name:'Days and four time,temperature pairs (Celsius)',type:'STRING']]
        fingerprint profileId:'0104', manufacturer:'LUMI', model:'lumi.airrtc.agl001', deviceJoinName:'Aqara Radiator Thermostat E1'
    }
    preferences {
        input name:'debugLogging',type:'bool',title:'Debug logging (30 minutes)',defaultValue:false
        input name:'pollEnabled',type:'bool',title:'Refresh settings every 15 minutes',defaultValue:true
    }
}
void installed() { initialize() }
void updated() { initialize() }
void initialize() {
    sendEvent(name:'driverVersion',value:VERSION)
    sendEvent(name:'supportedThermostatModes',value:'["off","heat"]')
    sendEvent(name:'supportedThermostatFanModes',value:'[]')
    clearLegacyStates()
    unschedule()
    if (settings.pollEnabled != false) runEvery15Minutes('poll')
    if (settings.debugLogging == true) runIn(1800,'logsOff')
}
void clearLegacyStates() {
    // E1 has no verified live valve feedback. Never infer it from 0x001B/0x0029.
    ['thermostatOperatingState','windowsState','nextHeatingSetpoint','coolingSetpoint'].each { name ->
        if (device.currentValue(name) != null) device.deleteCurrentState(name)
    }
    if (device.currentValue('operatingStateSupport') != 'unavailable')
        sendEvent(name:'operatingStateSupport',value:'unavailable')
}
void logsOff() { device.updateSetting('debugLogging',[value:'false',type:'bool']) }
void transmit(List<String> commands) {
    if (commands) sendHubCommand(new hubitat.device.HubMultiAction(commands,hubitat.device.Protocol.ZIGBEE))
}
List<String> dispatch(List<String> commands) { transmit(commands); [] }
Map params(Integer cluster) { cluster == 0xFCC0 ? [destEndpoint:1,mfgCode:0x115F] : [destEndpoint:1] }
List<String> readAttr(Integer cluster,Object attributes) { zigbee.readAttribute(cluster,attributes,params(cluster),250) }
List<String> writeAttr(Integer cluster,Integer attr,Integer type,Integer value) {
    zigbee.writeAttribute(cluster,attr,type,value,params(cluster),300) + readAttr(cluster,attr)
}
List<String> configure() { initialize(); refresh() }
void poll() { refresh() }
List<String> refresh() {
    clearLegacyStates()
    // Z2M initializes 040A and batteryVoltage. Local temperature is report-only.
    dispatch(readAttr(0x0201,0x0012) + readAttr(0x0001,0x0020) +
        readAttr(0xFCC0,[0x0271,0x0272,0x0273,0x0274,0x0277,0x0279,0x027B,0x027D,0x027E,0x040A]))
}
List<String> heat() { setThermostatMode('heat') }
List<String> off() { setThermostatMode('off') }
List<String> setThermostatMode(String mode) {
    if (!(mode in ['off','heat'])) throw new IllegalArgumentException('E1 supports heat/off; use setPreset for auto/away')
    dispatch(writeAttr(0xFCC0,0x0271,0x20,mode == 'heat' ? 1 : 0))
}
List<String> setHeatingSetpoint(Object value) {
    BigDecimal c = new BigDecimal(value.toString())
    if (getTemperatureScale() == 'F') c = (c - 32G) * 5G / 9G
    if (c < 5G || c > 30G) throw new IllegalArgumentException('Heating target must be 5 to 30 C')
    c = (c * 2G).setScale(0,BigDecimal.ROUND_HALF_UP) / 2G
    List<String> result = dispatch(writeAttr(0x0201,0x0012,0x29,(c * 100G).intValue()))
    heatingSample('requestedHeatingSample', c)
    return result
}
List<String> optionCommands(String name,String value) {
    Map spec = OPTIONS[name]
    if (!spec || !spec.values.containsKey(value)) throw new IllegalArgumentException("Invalid ${name}: ${value}")
    writeAttr(0xFCC0,spec.attr,0x20,spec.values[value])
}
List<String> setPreset(String value) { dispatch(optionCommands('preset',value)) }
List<String> setWindowDetection(String value) { dispatch(optionCommands('windowDetection',value)) }
List<String> setValveDetection(String value) { dispatch(optionCommands('valveDetection',value)) }
List<String> setChildLock(String value) { dispatch(optionCommands('childLock',value)) }
List<String> setScheduleEnabled(String value) { dispatch(optionCommands('scheduleEnabled',value)) }
List<String> setAwayPresetTemperature(Object value) {
    BigDecimal c = new BigDecimal(value.toString())
    if (c < -10G || c > 35G) throw new IllegalArgumentException('Away target must be -10 to 35 C')
    dispatch(writeAttr(0xFCC0,0x0279,0x23,(c * 100G).setScale(0,BigDecimal.ROUND_HALF_UP).intValue()))
}
List<String> calibrate() { dispatch(writeAttr(0xFCC0,0x0270,0x20,1)) }
List<String> identify() { dispatch(zigbee.command(0x0003,0x00,[destEndpoint:1],200,'0300')) }

@Field static final List<String> SCHEDULE_DAYS = ['mon','tue','wed','thu','fri','sat','sun']

List<String> readSchedule() { dispatch(readAttr(0xFCC0,0x0276)) }

List<String> setScheduleSettings(String schedule) {
    dispatch(zigbee.writeAttribute(0xFCC0,0x0276,0x41,'1A' + encodeSchedule(schedule),params(0xFCC0),1000) +
        readAttr(0xFCC0,0x0276))
}

String encodeSchedule(String schedule) {
    List<String> parts = schedule.trim().split(/[|]/, -1).toList()
    if (parts.size() != 5) throw new IllegalArgumentException('Provide days and exactly four transitions')
    int days = 0
    parts[0].split(',', -1).each { day ->
        int index = SCHEDULE_DAYS.indexOf(day.trim())
        if (index < 0) throw new IllegalArgumentException("Invalid day: ${day}")
        days |= 1 << (index + 1)
    }
    String result = String.format('04%02X', days)
    int previous = -1
    int duration = 0
    parts.drop(1).each { transition ->
        def match = transition.trim() =~ /^(\d{1,2}):(\d{2}),\s*(\d+(?:\.\d{1,2})?)$/
        if (!match.matches()) throw new IllegalArgumentException('Use HH:mm,temperature for each transition')
        int hour = match[0][1].toInteger()
        int minute = match[0][2].toInteger()
        BigDecimal temperature = match[0][3].toBigDecimal()
        if (hour > 23 || minute > 59 || temperature < 5G || temperature > 30G)
            throw new IllegalArgumentException('Use valid times and temperatures from 5 to 30 C')
        int time = hour * 60 + minute
        boolean wraps = previous >= 0 && time < previous
        if (previous >= 0) {
            int gap = time - previous + (wraps ? 1440 : 0)
            if (gap < 60) throw new IllegalArgumentException('Transitions must be at least one hour apart')
            duration += gap
        }
        if (duration > 1440) throw new IllegalArgumentException('The schedule must fit within 24 hours')
        result += String.format('%04X0000%04X', time | (wraps ? 0x8000 : 0), (temperature * 100G).intValueExact())
        previous = time
    }
    result
}

void reportSchedule(String raw) {
    if (raw.size() == 54 && raw.startsWith('1A')) raw = raw.substring(2)
    if (!(raw ==~ /(?i)04[0-9a-f]{50}/)) return
    int mask = Integer.parseInt(raw.substring(2,4),16)
    List days = SCHEDULE_DAYS.findAll { day -> (mask & (1 << (SCHEDULE_DAYS.indexOf(day) + 1))) != 0 }
    if (!days) return
    List transitions = []
    for (int offset = 4; offset < 52; offset += 12) {
        int time = Integer.parseInt(raw.substring(offset,offset+4),16) & 0x7FFF
        BigDecimal celsius = Integer.parseInt(raw.substring(offset+8,offset+12),16) / 100G
        if (time >= 1440 || celsius < 5G || celsius > 30G) return
        transitions << String.format('%02d:%02d,%s', time.intdiv(60),time % 60,celsius.toPlainString())
    }
    sendEvent(name:'scheduleSettings',value:days.join(',') + '|' + transitions.join('|'))
}

List<String> unsupported() { log.warn 'Unsupported by E1; use heat/off and setPreset'; [] }
List<String> auto() { unsupported() }
List<String> cool() { unsupported() }
List<String> emergencyHeat() { unsupported() }
List<String> fanAuto() { unsupported() }
List<String> fanCirculate() { unsupported() }
List<String> fanOn() { unsupported() }
List<String> setCoolingSetpoint(Object value) { unsupported() }
List<String> setThermostatFanMode(String value) { unsupported() }
List<String> setSchedule(Object value) { unsupported() }

void parse(String description) {
    if (settings.debugLogging == true) log.debug description
    try { Map msg = zigbee.parseDescriptionAsMap(description); if (msg) parseMap(msg) }
    catch (Exception e) { log.warn "E1 could not parse message: ${e.message}" }
}
void parseMap(Map msg) {
    Integer ep = hex(msg.endpoint ?: msg.sourceEndpoint)?.intValue()
    Integer cluster = msg.clusterInt != null ? msg.clusterInt as Integer : hex(msg.cluster ?: msg.clusterId)?.intValue()
    if (ep != 1 || cluster == null) return
    clearLegacyStates()
    sendEvent(name:'lastSeen',value:new Date().format("yyyy-MM-dd'T'HH:mm:ssXXX",location.timeZone),displayed:false)
    ([msg] + (msg.additionalAttrs ?: [])).each { Map attr ->
        if (attr.status != null && attr.status != '00') return
        if (attr.attrId == null || attr.value == null) return
        handleAttribute(cluster,hex(attr.attrId)?.intValue(),attr.value.toString())
    }
}
private void heatingSample(String attributeName, BigDecimal celsius) {
    BigDecimal target = getTemperatureScale() == 'F' ? celsius * 9G / 5G + 32G : celsius
    sendEvent(name: attributeName, value: "${target.setScale(1, BigDecimal.ROUND_HALF_UP)}|${now()}")
}

void temperatureEvent(String name,BigDecimal c) {
    BigDecimal value = getTemperatureScale() == 'F' ? c * 9G / 5G + 32G : c
    sendEvent(name:name,value:value.setScale(1,BigDecimal.ROUND_HALF_UP),unit:getTemperatureScale())
}
void presetEvent(Long n) {
    sendEvent(name:'setup',value:n == 3L ? 'true' : 'false')
    sendEvent(name:'preset',value:([0L:'manual',1L:'auto',2L:'away'][n] ?: 'unknown'))
}
void handleAttribute(Integer cluster,Integer attr,String raw) {
    if (cluster == 0xFCC0 && attr == 0x0276) { reportSchedule(raw); return }
    if (cluster == 0xFCC0 && attr == 0x00F7) { heartbeat(raw); return }
    Long n = hex(raw)
    if (n == null) return
    if (cluster == 0x0201 && attr in [0,0x0012] && n <= 65535L && n != 0x8000L) {
        BigDecimal c = (n >= 32768L ? n - 65536L : n) / 100G
        if (attr == 0) temperatureEvent('temperature',c)
        else { temperatureEvent('heatingSetpoint',c); temperatureEvent('thermostatSetpoint',c) }
    }
    if (cluster == 0x0001 && attr == 0x0020 && n != 255L && n <= 255L)
        sendEvent(name:'batteryVoltage',value:n / 10G,unit:'V')
    if (cluster != 0xFCC0) return
    if (attr == 0x0271 && n in [0L,1L]) sendEvent(name:'thermostatMode',value:n == 1L ? 'heat' : 'off')
    if (attr == 0x0272) presetEvent(n)
    OPTIONS.each { name,spec ->
        if (attr == spec.attr && name != 'preset') {
            def entry = spec.values.find { k,v -> v == n }
            sendEvent(name:name,value:entry ? entry.key : 'unknown')
        }
    }
    if (attr in [0x027A,0x027B] && n in [0L,1L])
        sendEvent(name:attr == 0x027A ? 'windowOpen' : 'calibrated',value:n == 1L ? 'true' : 'false')
    if (attr == 0x0275 && n in [0L,1L,4L]) sendEvent(name:'valveAlarm',value:n == 0L ? 'false' : 'true')
    if (attr == 0x027E) sendEvent(name:'sensor',value:([0L:'internal',1L:'external',2L:'external'][n] ?: 'unknown'))
    if (attr == 0x040A && n <= 100L) sendEvent(name:'battery',value:n,unit:'%')
    if (attr == 0x0279 && n <= 0xFFFFFFFFL) temperatureEvent('awayPresetTemperature',(n >= 0x80000000L ? n - 0x100000000L : n) / 100G)
}
// Xiaomi heartbeat is a sequence of tag, ZCL type, little-endian value.
void heartbeat(String raw) {
    if (!(raw ==~ /(?i)([0-9a-f]{2})+/)) return
    List<Integer> bytes = raw.toList().collate(2).collect { Integer.parseInt(it.join(''),16) }
    Map sizes = [0x10:1,0x20:1,0x21:2,0x22:3,0x23:4,0x24:5,0x25:6,0x28:1,0x29:2,0x2A:3,0x2B:4,0x30:1,0x31:2]
    Integer i = 0
    while (i + 2 <= bytes.size()) {
        Integer tag = bytes[i++], type = bytes[i++], size = sizes[type]
        if (size == null || i + size > bytes.size()) return
        Long n = 0L
        for (int j=0;j<size;j++) n |= (bytes[i+j] as Long) << (8*j)
        i += size
        if (type in [0x28,0x29,0x2A,0x2B] && (n & (1L << (size*8-1))) != 0L) n -= 1L << (size*8)
        switch (tag) {
            case 3: temperatureEvent('deviceTemperature',n as BigDecimal); break
            case 5: if (n >= 1L) sendEvent(name:'powerOutageCount',value:n-1L); break
            case 13:
                String fw = [((n >> 16) & 255L),((n >> 8) & 255L),(n & 255L)].join('').toInteger().toString().padLeft(4,'0')
                sendEvent(name:'firmwareVersion',value:'0.0.0_'+fw); break
            case 101: presetEvent(n); break
            case 102: temperatureEvent('temperature',n / 100G); break
            case 103:
                temperatureEvent('internalHeatingSetpoint', n / 100G)
                heatingSample('heartbeatHeatingSample', n / 100G)
                break
            case 104: sendEvent(name:'valveAlarm',value:n == 1L ? 'true' : 'false'); break
            case 105: if (n <= 100L) sendEvent(name:'battery',value:n,unit:'%'); break
        }
    }
}
Long hex(Object raw) { String s=raw?.toString(); s && s ==~ /[0-9a-fA-F]{1,12}/ ? Long.parseLong(s,16) : null }
