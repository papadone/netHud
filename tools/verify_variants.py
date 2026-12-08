#!/usr/bin/env python3
"""Inspect APK DEX tables, compiled ARSC/manifest, signatures and alignment.

Usage: JAVA_HOME=... ANDROID_HOME=... python3 tools/verify_variants.py
       NetHUD-dev.apk NetHUD-release.apk evidence-directory
No Gradle, external Python modules or decompiler required.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

FORBIDDEN = re.compile(r'simulat|simInject|simSheet|sim_scenario|sim_inject|sim_mode|NetHUD-PERF|perfLogCounter|scenarioDisplayName|ensureSimSheet|populateSimSheetList|SIM_INJECT|stressInject|STRESS_COMBO|PERFECT_NETWORK|REAL_HOME_WIFI|CONGESTED_WIFI|WEAK_SIGNAL|PACKET_LOSS|MICRO_FREEZES|LONG_FREEZE|NETWORK_HANDOFF|IDLE_BACKGROUND|MOBILE_FIELD_NETWORK', re.I)
SCENARIOS = 'PERFECT_NETWORK REAL_HOME_WIFI CONGESTED_WIFI WEAK_SIGNAL PACKET_LOSS MICRO_FREEZES LONG_FREEZE NETWORK_HANDOFF NO_INTERNET IDLE_BACKGROUND MOBILE_FIELD_NETWORK STRESS_COMBO'.split()


def dex_tables(data):
    assert data[:4] == b'dex\n'
    def u32(offset):
        return struct.unpack_from('<I', data, offset)[0]
    def uleb(offset):
        value = shift = 0
        while True:
            byte = data[offset]; offset += 1
            value |= (byte & 127) << shift
            if not byte & 128:
                return value, offset
            shift += 7
            assert shift < 35
    strings = []
    for i in range(u32(56)):
        offset = u32(u32(60) + 4*i)
        _, offset = uleb(offset)
        # Raw MUTF-8: forbidden identifiers are ASCII. No ambiguity for them.
        strings.append(data[offset:data.index(0, offset)].decode('utf-8', errors='replace'))
    types = [strings[u32(u32(68)+4*i)] for i in range(u32(64))]
    fields = []
    for i in range(u32(80)):
        cls, typ, name = struct.unpack_from('<HHI', data, u32(84)+8*i)
        fields.append(types[cls]+'::'+strings[name]+':'+types[typ])
    methods = []
    for i in range(u32(88)):
        cls, proto, name = struct.unpack_from('<HHI', data, u32(92)+8*i)
        methods.append(types[cls]+'::'+strings[name])
    classes = []
    defined_methods = []
    for i in range(u32(96)):
        offset = u32(100)+32*i
        classes.append(types[u32(offset)])
        cursor = u32(offset+24)
        if cursor == 0:
            continue
        counts = []
        for _ in range(4):
            count, cursor = uleb(cursor); counts.append(count)
        for count in counts[:2]:
            for _ in range(count):
                _, cursor = uleb(cursor); _, cursor = uleb(cursor)
        for count in counts[2:]:
            index = 0
            for _ in range(count):
                diff, cursor = uleb(cursor); index += diff
                _, cursor = uleb(cursor); _, cursor = uleb(cursor)
                defined_methods.append(methods[index])
    return dict(strings=strings, types=types, classes=classes, fields=fields,
                method_references=methods, defined_methods=defined_methods)


def verify(apk, variant, evidence):
    sdk = Path(os.environ['ANDROID_HOME'])/'build-tools/33.0.2'
    def run(label, args):
        result = subprocess.run([str(sdk/args[0]), *map(str, args[1:])], capture_output=True, text=True)
        text = result.stdout+result.stderr
        (evidence/(variant+'-'+label+'.log')).write_text(text)
        assert result.returncode == 0, (label, result.returncode)
        return text
    with zipfile.ZipFile(apk) as archive:
        assert archive.testzip() is None
        files = archive.namelist()
        tables = {k: [] for k in ['strings','types','classes','fields','method_references','defined_methods']}
        for name in files:
            if re.fullmatch(r'classes\d*\.dex', name):
                for key, values in dex_tables(archive.read(name)).items():
                    tables[key].extend(values)
        assert tables['classes']
        (evidence/(variant+'-zip.txt')).write_text('\n'.join(files)+'\n')
        (evidence/(variant+'-dex.json')).write_text(json.dumps(tables,ensure_ascii=False,indent=2)+'\n')
        run('alignment', ['zipalign','-c','-v','4',apk])
        signature = run('signature', ['apksigner','verify','--verbose','--print-certs',apk])
        assert 'Verified using v3 scheme (APK Signature Scheme v3): true' in signature
        resources = run('resources', ['aapt2','dump','resources',apk])
        manifest = run('manifest', ['aapt2','dump','xmltree',apk,'--file','AndroidManifest.xml'])
        badging = run('badging', ['aapt2','dump','badging',apk])
        assert "name='com.nethud.app'" in badging and "versionCode='605'" in badging and "versionName='0.6.5'" in badging
        assert "compileSdkVersion='33'" in badging
        assert "sdkVersion:'31'" in badging and "targetSdkVersion:'33'" in badging
        assert "android.permission.POST_NOTIFICATIONS" in manifest
        assert "Version %1$s" in resources and "Версия %1$s" in resources
        assert "Version 1.0" not in resources and "Версия 1.0" not in resources
        for name in ['AppVersion','NotificationPermission','StableMetricView']:
            assert 'Lcom/nethud/app/'+name+';' in tables['classes']
        for removed in ['AnimatedNumberView', 'NumberTransition', 'setCounterAnimations', 'hostResumed']:
            assert not any(removed in name for values in tables.values() for name in values), removed
        for method in ['Landroid/content/pm/PackageManager;::getPackageInfo',
                       'Lcom/nethud/app/AppVersion;::label',
                       'Lcom/nethud/app/NotificationPermission;::requestOnce']:
            assert method in tables['method_references'], method
        assert any(method.endswith('::requestPermissions') for method in tables['method_references'])
        # All existing user resources must still be compiled into both APKs.
        import xml.etree.ElementTree as ET
        root = Path(__file__).resolve().parents[1]
        for elem in ET.parse(root/'res/values/strings.xml').getroot():
            assert elem.tag+'/'+elem.attrib['name'] in resources, elem.attrib['name']
        for name in ['ThreadCpuSampler','MonitoringCore','QualityTimeline','TrafficWindow','CpuChartView','OverlayService','ResponseProbe','DnsProbe']:
            assert 'Lcom/nethud/app/'+name+';' in tables['classes']
        for name in ['copyPerfReport','updateCpuChart','updateDashboard','createDashboardPage']:
            assert 'Lcom/nethud/app/DashboardView;::'+name in tables['defined_methods'], name
        for name in ['beginDecision','finishDecision','probeEvidenceSince']:
            assert 'Lcom/nethud/app/MonitoringCore;::'+name in tables['defined_methods'], name
        assert 'Landroid/util/Log;::w' in tables['method_references']
        assert 'Landroid/util/Log;::e' in tables['method_references']
        if variant == 'release':
            hits = {key: [v for v in values if FORBIDDEN.search(v)] for key,values in tables.items()}
            assert not any(hits.values()), hits
            assert not FORBIDDEN.search(resources)
            assert not any(FORBIDDEN.search(name) for name in files)
            assert re.search(r':debuggable\(0x0101000f\)=false\b', manifest), manifest
            assert 'Landroid/util/Log;::i' not in tables['method_references']
        else:
            for name in ['SimulationSource','SimulationController','SimulationScenario']:
                assert 'Lcom/nethud/app/'+name+';' in tables['classes']
            assert all(name in tables['strings'] for name in SCENARIOS)
            assert 'NetHUD-PERF' in tables['strings']
            for name in ['inject','startScenario','resetScenario','activeInject']:
                assert 'Lcom/nethud/app/SimulationController;::'+name in tables['defined_methods']
            for name in ['createSimulationPanel','showSimulationSheet','refreshSimInjectRow']:
                assert 'Lcom/nethud/app/DashboardView;::'+name in tables['defined_methods']
            for name in ['drop','spike','freeze','loss','dip']:
                assert 'string/sim_inject_'+name in resources
            assert 'drawable/ic_simulation' in resources
            assert re.search(r':debuggable\(0x0101000f\)=true\b', manifest), manifest
    # NO_INTERNET is also a production domain constant, not unique to a scenario.
    # Its defining production classes are retained unchanged; sim types and resource
    # names are independently forbidden above.
    shared_domain_identifiers = ['NO_INTERNET', 'STABILITY_NO_INTERNET']
    result = dict(shared_production_identifiers_retained=shared_domain_identifiers, variant=variant, bytes=apk.stat().st_size, sha256=hashlib.sha256(apk.read_bytes()).hexdigest(),
                  dex_classes=len(tables['classes']), dex_defined_methods=len(tables['defined_methods']),
                  dex_all_strings=len(tables['strings']), zip_entries=len(files),
                  zipalign='PASS', signature_v3='PASS', resource_table='PASS',
                  counter_animation_components='ABSENT', stable_metric_view='PRESENT',
                  version_metadata='0.6.5 / 605', localized_version_format='PASS',
                  post_notifications_manifest_and_dex='PASS',
                  direct_dex_inspection='PASS', user_diagnostics_cpu_warnings_errors='PASS',
                  simulator='ABSENT' if variant=='release' else '12 scenarios, 5 injections, full UI present',
                  periodic_perf='ABSENT' if variant=='release' else 'PRESENT')
    return result, tables


if __name__ == '__main__':
    dev, release, folder = map(Path, sys.argv[1:])
    folder.mkdir(parents=True,exist_ok=True)
    results = {}; tables = {}
    for variant, apk in [('development',dev),('release',release)]:
        results[variant], tables[variant] = verify(apk, variant, folder)
    results['delta'] = {'apk_bytes_removed':results['development']['bytes']-results['release']['bytes'],
                        'dex_classes_removed':results['development']['dex_classes']-results['release']['dex_classes']}
    for key in ['classes','fields','defined_methods','strings']:
        removed = sorted(set(tables['development'][key])-set(tables['release'][key]))
        (folder/('removed-'+key+'.json')).write_text(json.dumps(removed,ensure_ascii=False,indent=2)+'\n')
    (folder/'apk-validation.json').write_text(json.dumps(results,indent=2)+'\n')
    print(json.dumps(results,indent=2))
