#!/usr/bin/env python3
"""Run via tools/run_heavy.sh; NETHUD_DNS_SOURCE_ROOT selects a RED snapshot."""
import os, shutil, subprocess, tempfile
from pathlib import Path
root=Path(__file__).resolve().parents[1]
source=Path(os.environ.get('NETHUD_DNS_SOURCE_ROOT',root))
jdk=Path(os.environ['NETHUD_JDK']) if 'NETHUD_JDK' in os.environ else Path(shutil.which('javac')).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix='nethud-dns-') as tmp:
    files=[source/'src/com/nethud/app'/f'{n}.java' for n in 'ChannelStateClassifier ChannelStateStabilizer FlowStabilityMonitor NetworkRateBaseline LatencyBaseline QualityClassifier NetSnapshot ResponseProbe DnsProbe LatencyListener ReachabilityClassifier ReachabilityEvidence TrafficSnapshot DnsTelemetry ChannelStateHistory QualityHistory NetHistorySnapshot MonitoringCore TrafficWindow QualityTimeline'.split()]
    files += sorted((root/'test/support').rglob('*.java')) + [root/'test/DnsPacketSuite.java']
    subprocess.run([str(jdk/'bin/javac'),'--release','11','-d',tmp,*map(str,files)],check=True)
    raise SystemExit(subprocess.run([str(jdk/'bin/java'),'-cp',tmp,'com.nethud.app.DnsPacketSuite'],timeout=60).returncode)
