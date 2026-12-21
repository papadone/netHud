#!/usr/bin/env python3
"""Production simulator + NetMonitor fixture. Invoke through tools/run_heavy.sh.
NETHUD_SIM_SOURCE_ROOT selects exact old production inputs for RED.
The dashboard method is extracted verbatim into platform-shaped view fixtures.
"""
import hashlib,os,shutil,subprocess,sys,tempfile
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
SOURCE=Path(os.environ.get('NETHUD_SIM_SOURCE_ROOT',ROOT))
sys.path.insert(0,str(ROOT/'tools'))
from source_sets import project
configured=os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME')
JDK=Path(configured) if configured else Path(shutil.which('javac') or '').resolve().parents[1]
names='ChannelStateClassifier ChannelStateStabilizer FlowStabilityMonitor NetworkRateBaseline LatencyBaseline QualityClassifier NetSnapshot ResponseProbe DnsProbe LatencyListener ReachabilityClassifier ReachabilityEvidence TrafficSnapshot DnsTelemetry ChannelStateHistory QualityHistory NetHistorySnapshot MonitoringCore TrafficWindow QualityTimeline HudConfig HudColors NetLoadSnapshot PollingIntervals ThreadCpuSampler NetworkDirtyListener ScreenStateListener'.split()
files=[SOURCE/'src/com/nethud/app'/f'{n}.java' for n in names]
files+=sorted(p for p in (SOURCE/'variants/development/src').rglob('*.java')
              if p.name.startswith('Simulation'))
files += [p for p in (ROOT/'test/support').rglob('*.java') if p.name not in ('SystemClock.java','NetworkCapabilities.java')]
files += sorted((ROOT/'test/sensors/support').rglob('*.java'))
files += [ROOT/'test/SimulationSuite.java']
text=(SOURCE/'src/com/nethud/app/DashboardView.java').read_text()
start=text.index('    private void refreshSimInjectRow()')
end=text.index('\n\n\n    private String scenarioDisplayName',start)
method=text[start:end]
fixture='''package com.nethud.app;
final class DashboardInjectionFixture {
 static final int VISIBLE=0,GONE=8;boolean settingsOpen;final int text=10;
 static final int[] SIM_INJECT_TYPES={1,2,5,3,4};
 static final class Theme {int danger=20;} final Theme theme=new Theme();
 static final class TextView {int color;void setTextColor(int c){color=c;}}
 static final class Row {int visibility;void setVisibility(int v){visibility=v;}}
 Row simInjectRow=new Row();TextView[] simInjectButtons=new TextView[5];
 DashboardInjectionFixture(){for(int i=0;i<5;i++)simInjectButtons[i]=new TextView();}
 int selected(){refreshSimInjectRow();if(simInjectRow.visibility!=VISIBLE)return 0;
 for(int i=0;i<5;i++)if(simInjectButtons[i].color==theme.danger)return SIM_INJECT_TYPES[i];return 0;}
'''+method+'\n}\n'
scenario_text=(SOURCE/'variants/development/src/com/nethud/app/SimulationScenario.java').read_text()
weak_comment=scenario_text[scenario_text.index('// Слабый сигнал:'):scenario_text.index('\"WEAK_SIGNAL\"')]
weak_contract='FREEZE' in weak_comment and 'OK -> WARNING -> OK' not in weak_comment
print('Verbatim dashboard method SHA256='+hashlib.sha256(method.encode()).hexdigest(),flush=True)
with tempfile.TemporaryDirectory(prefix='nethud-simulation-') as tmp:
    work=Path(tmp);monitor=work/'NetMonitor.java'
    monitor.write_text(project((SOURCE/'src/com/nethud/app/NetMonitor.java').read_text(),True,'NetMonitor.java'))
    dashboard=work/'DashboardInjectionFixture.java';dashboard.write_text(fixture)
    files += [monitor,dashboard]
    subprocess.run([str(JDK/'bin/javac'),'--release','11','-encoding','UTF-8','-d',str(work/'classes'),*map(str,files)],check=True)
    raise SystemExit(subprocess.run([str(JDK/'bin/java'),'-Dnethud.weakDescriptionHasFreeze='+str(weak_contract).lower(),'-cp',str(work/'classes'),'com.nethud.app.SimulationSuite',sys.argv[1] if len(sys.argv)>1 else 'all'],timeout=90).returncode)
