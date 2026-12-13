// Run with Groovy 2.4: groovy test-driver.groovy LOCAL_DRIVER [PATCHED_COMMUNITY_DRIVER]
assert args.length in [1, 2]

def fixture = { File source ->
    Map attributes = [:]
    List events = []
    List schedules = []
    List sent = []
    Map clock = [value: 1_000_000L]
    Map ctx = [
        metadata: { Closure ignored -> },
        device: [currentValue: { String name -> attributes[name] }],
        state: [:],
        settings: [enableInput: false],
        logEnable: false,
        txtEnable: false,
        powerCalibration: null,
        voltageCalibration: null,
        currentCalibration: null,
        acFrequencyCalibration: null,
        runIn: { int secs, String handler -> schedules << [secs, handler] },
        unschedule: { String handler -> schedules.removeAll { it == [60, handler] } },
        runEvery1Minute: { String handler -> schedules << [60, handler] },
        now: { clock.value },
        sendHubCommand: { action -> sent.addAll(action.commands) },
        zigbee: [
            parseDescriptionAsMap: { String ignored -> attributes.message },
            readAttribute: { Object... parameters -> [['read', *parameters]] },
            configureReporting: { Object... parameters -> [['configure', *parameters]] },
            writeAttribute: { Object... parameters -> [['write', *parameters]] },
            command: { Object... parameters -> [['command', *parameters]] },
            on: { [['on']] },
            off: { [['off']] }
        ],
        sendEvent: { Map event ->
            attributes[event.name] = event.value
            events << event
        }
    ]
    // Hubitat supplies these types on the hub; the offline tests inspect commands before dispatch.
    GroovyClassLoader loader = new GroovyClassLoader()
    loader.parseClass('''package hubitat.device
        class HubAction {}
        class HubMultiAction {
            List commands
            HubMultiAction(List commands, Protocol protocol) { this.commands = commands }
        }
        enum Protocol { ZIGBEE }
    ''')
    loader.parseClass('package hubitat.zigbee.zcl; class DataType {}')
    def driver = new GroovyShell(loader, new Binding(ctx)).parse(source)
    driver.run()
    [
        driver: driver, attributes: attributes, events: events, schedules: schedules, settings: ctx.settings,
        clock: clock, sent: sent,
        report: { Map message ->
            attributes.message = [endpoint: '01'] + message
            driver.parse('test message')
        }
    ]
}

def local = fixture(new File(args[0]))
local.report(cluster: '0006', attrId: '0000', value: '00')
local.report(cluster: '0006', attrId: '0000', value: 'FF')
assert local.events*.value == ['off']
local.report(cluster: '0B04', attrId: '050B', value: 'FF9C', additionalAttrs: [
    [attrId: '0505', value: '59D8'],
    [attrId: '0508', value: '0009'],
    [attrId: '0604', value: '0001'],
    [attrId: '0605', value: '000A']
])
assert local.attributes.power == -10
assert local.attributes.voltage == 230
assert local.attributes.amperage == 0.09
local.report(cluster: '0B04', attrId: '050B', value: '8000')
local.report(cluster: '0B04', attrId: '0505', value: 'FFFF')
assert local.attributes.power == -10
assert local.attributes.voltage == 230
local.report(cluster: '0702', attrId: '0000', value: '0000000186A0', additionalAttrs: [
    [attrId: '0001', value: '000000000001'],
    [attrId: '0300', value: '00'],
    [attrId: '0301', value: '000002'],
    [attrId: '0302', value: '0003E8']
])
assert local.attributes.energy == 200
assert local.attributes.producedEnergy == 0.002
local.driver.pollEnergyIfStale()
assert local.sent.empty
local.report(cluster: '0006', attrId: '0000', value: '01')
local.driver.pollEnergyIfStale()
assert local.sent.empty
local.clock.value += 60_000L
local.driver.pollEnergyIfStale()
assert local.sent == [['read', 0x0702, 0, [destEndpoint: 1], 200]]
local.report(cluster: '0702', attrId: '0000', value: '0000000186A0')
local.driver.pollEnergyIfStale()
assert local.sent.size() == 1
local.report(cluster: '0006', attrId: '0000', value: '00')
local.report(cluster: '0702', attrId: '0000', value: '000000030D40', additionalAttrs: [[attrId: '0300', value: '01']])
assert local.attributes.energy == 200

assert !local.driver.configure().any { row -> row.contains([destEndpoint: 2]) || row[0] in ['on', 'off', 'command'] }
assert local.driver.on() == [['on'], ['read', 6, 0, [destEndpoint: 1], 200]]
assert local.driver.off() == [['off'], ['read', 6, 0, [destEndpoint: 1], 200]]
assert local.driver.identify() == [['command', 0x0003, 0x00, [destEndpoint: 1], 200, '0500']]
assert local.driver.setInputSwitchType('momentary') == null
local.settings.enableInput = true
assert local.driver.configure().contains(['read', 7, 0, [destEndpoint: 2], 200])
local.report(endpoint: '02', cluster: '0007', attrId: '0000', value: '01')
assert local.schedules == [[60, 'pollEnergyIfStale'], [1, 'bindSwitchInput']]
assert local.driver.setInputSwitchType('toggle')[0] == ['write', 7, 0, 0x30, 0, [destEndpoint: 2], 200]
local.report(sourceEndpoint: '02', cluster: '0006', command: '01', isClusterSpecific: true)
local.report(sourceEndpoint: '02', cluster: '0005', command: '05', data: ['00', '00', '02'], isClusterSpecific: true)
local.report(sourceEndpoint: '02', cluster: '0005', command: '05', data: ['00', '00', '02'], isClusterSpecific: true)
assert local.attributes.switch == 'off'
assert local.events.findAll { it.name == 'inputAction' }*.value == ['on', 'double', 'double']
println 'Local driver fixtures passed.'

if (args.length == 2) {
    def upstream = fixture(new File(args[1]))
    upstream.report(cluster: '0B04', attrId: '050B', value: 'FF9C', additionalAttrs: [
        [attrId: '0505', value: '59D8'], [attrId: '0508', value: '0009']
    ])
    // The existing community driver uses locale-sensitive String.format().
    assert upstream.attributes.power.replace(',', '.').toBigDecimal() == -1
    assert upstream.attributes.voltage.replace(',', '.').toBigDecimal() == 230
    assert upstream.attributes.amperage.replace(',', '.').toBigDecimal() == 0.09
    upstream.report(cluster: '0B04', attrId: '050B', value: '8000')
    upstream.report(cluster: '0B04', attrId: '0505', value: 'FFFF')
    upstream.report(cluster: '0702', attrId: '0000', value: 'FFFFFFFFFFFF')
    upstream.report(cluster: '0006', attrId: '0000', value: 'FF')
    assert upstream.events.size() == 3
    println 'Community patch fixtures passed.'
}
