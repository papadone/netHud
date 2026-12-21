#!/usr/bin/env python3
"""Offline production-NetMonitor integration fixture. Run through tools/run_heavy.sh.

NETHUD_SENSOR_SOURCE_ROOT can point at an earlier full source snapshot for RED
reproduction with the same current tests. NETHUD_SENSOR_VARIANT selects only the
source projection (no APK/SDK); both sensor suites remain independent of APKs.
"""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = Path(os.environ.get('NETHUD_SENSOR_SOURCE_ROOT', str(ROOT)))
sys.path.insert(0, str(ROOT/'tools'))
from source_sets import project

configured = os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME')
JDK = Path(configured) if configured else Path(shutil.which('javac') or '').resolve().parents[1]
variant = os.environ.get('NETHUD_SENSOR_VARIANT', 'development')
if variant not in ('development','release'):
    sys.exit('sensor fixture: unknown source projection')
EVIDENCE = Path(os.environ.get('NETHUD_SENSOR_EVIDENCE', os.environ.get('NETHUD_TEST_EVIDENCE',str(ROOT/'docs/evidence/06.1'))+'/sensors'))
EVIDENCE.mkdir(parents=True,exist_ok=True)
names = ('ChannelStateClassifier ChannelStateStabilizer FlowStabilityMonitor NetworkRateBaseline LatencyBaseline QualityClassifier NetSnapshot ResponseProbe DnsProbe LatencyListener ReachabilityClassifier ReachabilityEvidence TrafficSnapshot DnsTelemetry ChannelStateHistory QualityHistory NetHistorySnapshot MonitoringCore TrafficWindow QualityTimeline HudConfig HudColors NetLoadSnapshot PollingIntervals ThreadCpuSampler NetworkDirtyListener ScreenStateListener').split()
sources = [SOURCE/'src/com/nethud/app'/f'{name}.java' for name in names]
sources += sorted(p for p in (SOURCE/'variants/development/src').rglob('*.java')
                  if p.name.startswith('Simulation'))
# Preserve old strict Android stubs for existing suites. The controlled clock and
# stateful network constants here are a separate integration fixture only.
sources += [p for p in (ROOT/'test/support').rglob('*.java') if p.name not in ('SystemClock.java','NetworkCapabilities.java')]
sources += sorted((ROOT/'test/sensors/support').rglob('*.java'))
sources += [ROOT/'test/SensorSuite.java']
with tempfile.TemporaryDirectory(prefix='nethud-sensors-') as work:
    work=Path(work)
    monitor=work/'NetMonitor.java'
    monitor.write_text(project((SOURCE/'src/com/nethud/app/NetMonitor.java').read_text(), variant=='development', 'NetMonitor.java'))
    out=work/'classes';out.mkdir()
    commands = [('compile',[str(JDK/'bin/javac'),'--release','11','-encoding','UTF-8','-d',str(out),*map(str,sources),str(monitor)]),
                ('suite',[str(JDK/'bin/java'),'-cp',str(out),'com.nethud.app.SensorSuite',sys.argv[1] if len(sys.argv)>1 else 'all'])]
    for name,args in commands:
        result=subprocess.run(args,capture_output=True,text=True)
        (EVIDENCE/(name+'.log')).write_text(result.stdout+result.stderr)
        print(result.stdout+result.stderr,end='',flush=True)
        if result.returncode:
            sys.exit(result.returncode)
