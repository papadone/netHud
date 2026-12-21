#!/usr/bin/env python3
"""Offline JDK17 tests. Invoke through vps-heavy (or bash test.sh). No SDK/APK/network."""
from pathlib import Path
import json, os, shutil, signal, subprocess, sys, tempfile, time
ROOT = Path(__file__).resolve().parents[1]
configured_jdk = os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME')
compiler = shutil.which('javac')
if not configured_jdk and not compiler:
    sys.exit('test: JDK17 required; set NETHUD_JDK / JAVA_HOME or put javac17 on PATH')
JDK = Path(configured_jdk) if configured_jdk else Path(compiler).resolve().parents[1]
for executable in ['java', 'javac']:
    if not (JDK / 'bin' / executable).is_file():
        sys.exit('test: incomplete JDK: ' + str(JDK))
version = subprocess.run([str(JDK / 'bin/javac'), '-version'], capture_output=True, text=True, check=True)
if not (version.stdout + version.stderr).strip().startswith('javac 17.'):
    sys.exit('test: JDK17 required')
LABEL = sys.argv[1] if len(sys.argv) > 1 else 'current'
EVIDENCE = Path(os.environ.get('NETHUD_TEST_EVIDENCE', str(ROOT / 'docs/evidence' / LABEL)))
EVIDENCE.mkdir(parents=True, exist_ok=True)
WORK = Path(tempfile.mkdtemp(prefix='nethud-03-'))
metrics = []

def memory():
    return {k: int(v.split()[0])*1024 for k,v in (l.split(':',1) for l in Path('/proc/meminfo').read_text().splitlines()) if k in ('MemAvailable','SwapFree','SwapTotal')}

def family_usage(pid):
    records = {}
    for path in Path('/proc').glob('[0-9]*/stat'):
        try:
            raw=path.read_text(); parts=raw[raw.rfind(')')+2:].split()
            records[int(path.parent.name)]=(int(parts[1]), int(parts[21])*os.sysconf('SC_PAGE_SIZE'), (int(parts[11])+int(parts[12]))/os.sysconf('SC_CLK_TCK'))
        except (OSError,ValueError,IndexError): pass
    family={pid}
    while True:
        new=family | {p for p,v in records.items() if v[0] in family}
        if new == family: break
        family=new
    return sum(records[p][1] for p in family if p in records), sum(records[p][2] for p in family if p in records)

def run(name,args):
    before=memory(); disk=shutil.disk_usage(ROOT)
    if before['MemAvailable'] < 1536*1024**2 or disk.free < 128*1024**2:
        raise RuntimeError('Unsafe resource headroom')
    start=time.monotonic(); peak=0; cpu=0; minimum=before['MemAvailable']; stopped=False
    with (EVIDENCE/(name+'.txt')).open('w') as stream:
        p=subprocess.Popen([str(a) for a in args],stdout=stream,stderr=subprocess.STDOUT,start_new_session=True)
        while p.poll() is None:
            rss,seconds=family_usage(p.pid); peak=max(peak,rss); cpu=max(cpu,seconds)
            minimum=min(minimum,memory()['MemAvailable'])
            if minimum < 1024**3:
                os.killpg(p.pid,signal.SIGTERM); stopped=True
                try: p.wait(timeout=3)
                except subprocess.TimeoutExpired: os.killpg(p.pid,signal.SIGKILL)
                break
            time.sleep(.02)
        code=p.wait()
    row=dict(check=name,exit=code,wall_seconds=round(time.monotonic()-start,3),peak_tree_rss_bytes_sampled_20ms=peak,tree_cpu_seconds_sampled=cpu,min_mem_available_bytes=minimum,before=before,after=memory(),disk_free_before=disk.free,work_bytes=sum(p.stat().st_size for p in WORK.rglob('*') if p.is_file()),stopped=stopped)
    metrics.append(row); (EVIDENCE/'resources.json').write_text(json.dumps(metrics,indent=2)+'\n')
    print(json.dumps(row),flush=True)
    print((EVIDENCE/(name+'.txt')).read_text(),end='',flush=True)
    return code

names=('ChannelStateClassifier ChannelStateStabilizer FlowStabilityMonitor NetworkRateBaseline LatencyBaseline QualityClassifier NetSnapshot SimulationSource SimulationController SimulationScenario ResponseProbe DnsProbe LatencyListener ReachabilityClassifier ReachabilityEvidence TrafficSnapshot DnsTelemetry ChannelStateHistory QualityHistory NetHistorySnapshot').split()
names += [n for n in ('MonitoringCore','TrafficWindow','QualityTimeline') if (ROOT/'src/com/nethud/app'/f'{n}.java').exists()]
# Test fixtures always include the simulator, independently of the APK variant.
sources=[ROOT/('variants/development/src/com/nethud/app' if n.startswith('Simulation')
               else 'src/com/nethud/app')/f'{n}.java' for n in names]
sources+=sorted((ROOT/'test/support').rglob('*.java'))
try:
    # Historical suite has the original class name, so compile in a separate directory.
    results=[]
    suites=[('historical',ROOT/'test/RegressionSuite.java','RegressionSuite')]
    if (ROOT/'test/CoreSuite.java').exists(): suites.append(('core',ROOT/'test/CoreSuite.java','CoreSuite'))
    if (ROOT/'test/ReviewSuite.java').exists(): suites.append(('review',ROOT/'test/ReviewSuite.java','ReviewSuite'))
    for name,suite,main in suites:
        out=WORK/name; out.mkdir()
        if run(name+'-compile',[JDK/'bin/javac','--release','11','-encoding','UTF-8','-d',out,*sources,suite]):
            results.append(2); continue
        code=run(name,[JDK/'bin/java','-cp',out,'com.nethud.app.'+main])
        if name == 'historical':
            lines=(EVIDENCE/(name+'.txt')).read_text().splitlines()
            actual=[line.strip() for line in lines if line.strip().startswith('FAIL ')]
            expected=[
                'FAIL classify(0,0,0,1,1)  [got=0 expect=4]',
                'FAIL обе пробы LOSS при живом канале -> FREEZE  []']
            accepted=code==1 and actual==expected and lines[-1]=='2 FAILED'
            (EVIDENCE/'historical-expectations.json').write_text(json.dumps(
                dict(accepted=accepted,actual=actual,expected=expected,
                     reason='NH-004 approved semantics; original suite unchanged'),ensure_ascii=False,indent=2)+'\n')
            print('Historical approved differences: '+('PASS' if accepted else 'FAIL'))
            results.append(0 if accepted else 1)
        else:
            results.append(code)
    if (ROOT/'test/SensorSuite.java').exists():
        results.append(run('sensors', [sys.executable, ROOT/'test/sensors.py', 'all']))
    for script in ['dns_packets.py', 'app_helpers.py', 'app_contracts.py', 'update_rules.py', 'update_install.py', 'update_flow.py', 'install_timeline.py', 'simulation.py', 'hud_color.py', 'stable_metrics.py', 'digital_settings.py', 'dashboard_lifecycle.py', 'settings_composition.py', 'settings_layout.py', 'quick_settings.py', 'panel_gestures.py']:
        results.append(run(script[:-3], [sys.executable, ROOT/'test'/script]))
    sys.exit(1 if any(results) else 0)
finally:
    shutil.rmtree(WORK)
