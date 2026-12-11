import org.codehaus.groovy.control.CompilerConfiguration
class DriverHarness extends Script {
    def events=[], sent=[], data=[:], jobs=[:], state=[:], settings=[:], current=[:]
    String scale='C'
    def device=[deviceNetworkId:'1234',zigbeeId:'54EF441000E2C6B0',
        currentValue:{ k -> current[k] },deleteCurrentState:{ k -> current.remove(k) },
        updateDataValue:{ k,v -> data[k]=v },updateSetting:{ k,v -> settings[k]=v.value }]
    def location=[timeZone:TimeZone.getTimeZone('Europe/Sofia')]
    def log=[warn:{ x -> },debug:{ x -> }]
    def zigbee=new ZigbeeStub()
    def run() {}
    def metadata(Closure c) {}
    def getTemperatureScale() { scale }
    long now() { 123456789L }
    def sendEvent(Map m) { events << m; current[m.name]=m.value }
    def unschedule(String s=null) { if(s) jobs.remove(s); else jobs.clear() }
    def runIn(int n,String s) { jobs[s]=n }
    def runEvery15Minutes(String s) { jobs[s]=900 }
    def sendHubCommand(action) { sent << action }
}
class ZigbeeStub {
    def calls=[]
    def parseDescriptionAsMap(String s) { throw new IllegalArgumentException('malformed') }
    def methodMissing(String name,args) { calls << [name:name,args:args.toList()]; [name] }
}
def loader=new GroovyClassLoader(this.class.classLoader,new CompilerConfiguration(scriptBaseClass:DriverHarness.name))
loader.parseClass('package hubitat.device; enum Protocol { ZIGBEE }')
loader.parseClass('package hubitat.device; class HubMultiAction { HubMultiAction(Object a,Object b) {} }')
def d=loader.parseClass(new File(args[0])).newInstance(); d.run()
def report={ c,a,v -> d.parseMap([endpoint:'01',cluster:c,attrId:a,value:v]) }
def reject={ Closure c -> boolean caught=false; try { c() } catch(IllegalArgumentException e) { caught=true }; assert caught }
d.current.thermostatOperatingState='idle'; d.current.windowsState='open'
d.initialize()
assert !d.current.containsKey('thermostatOperatingState')
assert !d.current.containsKey('windowsState')
assert d.current.operatingStateSupport=='unavailable'
assert d.current.supportedThermostatModes=='["off","heat"]'
d.configure()
assert !d.zigbee.calls.find { it.name=='writeAttribute' }
assert !d.zigbee.calls.find { it.name=='readAttribute' && it.args[0]==0x0201 && it.args[1]!=0x0012 }
d.zigbee.calls.clear(); d.heat()
assert d.zigbee.calls[0].args[0..4]==[0xFCC0,0x0271,0x20,1,[destEndpoint:1,mfgCode:0x115F]]
assert !d.current.containsKey('thermostatMode') // no optimistic state
report('FCC0','0271','01'); assert d.current.thermostatMode=='heat'
report('FCC0','0272','00'); assert d.current.preset=='manual'
report('FCC0','0272','01'); assert d.current.preset=='auto'; assert d.current.thermostatMode=='heat'
report('FCC0','0272','03'); assert d.current.setup=='true'; assert d.current.preset=='unknown'
report('FCC0','027A','00'); assert d.current.windowOpen=='false'
report('FCC0','027A','01'); assert d.current.windowOpen=='true'
report('FCC0','0275','04'); assert d.current.valveAlarm=='true'
report('FCC0','027E','02'); assert d.current.sensor=='external'
report('FCC0','027B','01'); assert d.current.calibrated=='true'
report('FCC0','040A','57'); assert d.current.battery==87L
report('0001','0020','1F'); assert d.current.batteryVoltage==3.1G
report('0201','0000','FF9C'); assert d.current.temperature==-1G
report('0201','0000','8000'); assert d.current.temperature==-1G
report('0201','001B','04'); report('0201','0029','0001')
assert !d.current.containsKey('thermostatOperatingState')
d.parseMap([endpoint:'02',cluster:'0201',attrId:'0012',value:'0834'])
assert !d.current.containsKey('heatingSetpoint')
d.parseMap([endpoint:'01',cluster:'0201',attrId:'0012',value:'0834',additionalAttrs:[[attrId:'0000',value:'0898'],[attrId:'0012',value:'FFFF',status:'86']]])
assert d.current.heatingSetpoint==21G; assert d.current.temperature==22G
d.zigbee.calls.clear(); d.setHeatingSetpoint(21.5)
assert d.zigbee.calls[0].args[0..3]==[0x0201,0x0012,0x29,2150]
assert d.current.heatingSetpoint==21G
assert d.current.requestedHeatingSample=='21.5|123456789'
reject { d.setHeatingSetpoint(4) }; reject { d.setHeatingSetpoint(31) }
reject { d.setThermostatMode('auto') }; reject { d.setPreset('invalid') }
d.setScale('F'); d.zigbee.calls.clear(); d.setHeatingSetpoint(68)
assert d.zigbee.calls[0].args[3]==2000
assert d.current.requestedHeatingSample=='68.0|123456789'
report('0201','0000','07D0'); assert d.current.temperature==68G
d.setScale('C')
// Heartbeat: preset manual, local 22 C, internal target 5 C, battery 80.
report('FCC0','00F7','652000662998086729F401692050')
assert d.current.temperature==22G
assert d.current.internalHeatingSetpoint==5G
assert d.current.heartbeatHeatingSample=='5.0|123456789'
assert d.current.heatingSetpoint==21G // heartbeat target must not overwrite occupied target
assert d.current.battery==80L
report('FCC0','00F7','0D2319080000'); assert d.current.firmwareVersion=='0.0.0_0825'
report('FCC0','00F7','0328FE'); assert d.current.deviceTemperature==-2G
report('FCC0','00F7','6629'); report('FCC0','00F7','nothex'); d.parse('malformed')
d.zigbee.calls.clear(); d.calibrate(); assert d.zigbee.calls[0].args[0..3]==[0xFCC0,0x0270,0x20,1]
d.zigbee.calls.clear(); d.setPreset('manual'); assert d.zigbee.calls[0].args[0..3]==[0xFCC0,0x0272,0x20,0]
println 'PASS: E1 protocol mappings, reports, heartbeat, boundary validation and honest operating state'
def schedule='mon,fri|08:00,24|18:00,17|23:00,22|08:00,22'
def packet='042201E0000009600438000006A405640000089881E000000898'
assert d.encodeSchedule(schedule)==packet
report('FCC0','0276',packet); assert d.current.scheduleSettings==schedule
reject { d.encodeSchedule('mon|08:00,24|08:30,17|23:00,22|08:00,22') }
println 'PASS: E1 schedule encoding and readback'
