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


def signer_identity(signature, variant):
    assert 'Number of signers: 1' in signature.splitlines()
    def digest(kind):
        values = re.findall(rf'^Signer #1 {kind} SHA-256 digest: ([0-9a-f]{{64}})$', signature, re.M)
        assert len(values) == 1, kind
        return values[0]
    cert = digest('certificate')
    pin = 'NETHUD_DEV_CERT_SHA256' if variant == 'development' else 'NETHUD_RELEASE_CERT_SHA256'
    if pin in os.environ:
        assert cert == os.environ[pin].lower(), variant
    return dict(certificate_sha256=cert, public_key_sha256=digest('public key'))


def check_pair(dev, release):
    for key in ('certificate_sha256', 'public_key_sha256'):
        assert dev[key] != release[key], 'shared ' + key


def check_identity(variant, badging, manifest, resources, files, tables, run, apk):
    dev = variant == 'development'
    package = 'com.nethud.app.dev' if dev else 'com.nethud.app'
    label = 'NetHUD DEV' if dev else 'NetHUD'
    icon = 'ic_launcher_dev' if dev else 'ic_launcher'
    round_icon = icon if dev else 'ic_launcher_round'
    assert badging.startswith(f"package: name='{package}' ")
    assert f' A: package="{package}"' in manifest and 'sharedUserId' not in manifest
    assert f'Package name={package} id=7f' in resources.splitlines()
    assert "launchable-activity: name='com.nethud.app.MainActivity'  label='' icon=''" in badging
    assert f"application: label='{label}' icon='res/mipmap-anydpi-v26/{icon}.xml'" in badging
    for suffix in ('', '-ru'):
        assert f"application-label{suffix}:'{label}'" in badging.splitlines()
    permissions = re.findall(r"^uses-permission: name='android.permission.([A-Z_]+)'", badging, re.M)
    expected_permissions = {'ACCESS_NETWORK_STATE', 'INTERNET', 'SYSTEM_ALERT_WINDOW',
                            'FOREGROUND_SERVICE', 'POST_NOTIFICATIONS', 'RECEIVE_BOOT_COMPLETED'}
    if not dev:
        expected_permissions.add('REQUEST_INSTALL_PACKAGES')
    assert set(permissions) == expected_permissions

    def ref(name):
        match = re.search(rf'^ +resource (0x[0-9a-f]+) {re.escape(name)}$', resources, re.M)
        assert match, name
        return '@' + match[1]

    def attr(block, key, value):
        assert re.search(rf':{key}\(0x[0-9a-f]+\)={re.escape(value)}(?: |$)', block, re.M), key

    blocks = re.split(r'E: (?:activity|service|receiver|provider|activity-alias) ', manifest)
    app = blocks[0]
    def component(name):
        hits = [block for block in blocks[1:] if re.search(r':name\(0x[0-9a-f]+\)="(?:com\.nethud\.app\.|\.)'+name+r'"', block)]
        assert len(hits) == 1, name
        return hits[0]
    activity, service, tile, receiver = (component(name) for name in ('MainActivity','OverlayService','MonitoringTile','BootReceiver'))
    attr(app, 'label', ref('string/app_name'))
    attr(app, 'icon', ref('mipmap/' + icon))
    attr(app, 'roundIcon', ref('mipmap/' + round_icon))
    attr(app, 'allowBackup', 'false')
    attr(app, 'usesCleartextTraffic', 'false')
    expected_components = ['activity', 'activity', 'service', 'service', 'receiver'] if dev else ['activity', 'activity', 'service', 'receiver', 'service', 'service', 'receiver']
    assert re.findall(r'E: (activity|service|receiver) ', manifest) == expected_components
    for block, name in [(activity, 'MainActivity'), (service, 'OverlayService'), (receiver, 'BootReceiver')]:
        attr(block, 'name', '"' + ('com.nethud.app.' if dev else '.') + name + '"')
        attr(block, 'exported', 'true' if name == 'MainActivity' else 'false')
        if name != 'MainActivity':
            attr(block, 'directBootAware', 'true')
        assert 'Lcom/nethud/app/' + name + ';' in tables['classes']
    tile_class = 'com.nethud.app.MonitoringTile'
    attr(tile, 'name', '"' + (tile_class if dev else '.MonitoringTile') + '"')
    attr(tile, 'exported', 'true')
    attr(tile, 'permission', '"android.permission.BIND_QUICK_SETTINGS_TILE"')
    attr(tile, 'label', ref('string/app_name'))
    attr(tile, 'icon', ref('drawable/ic_stat_nethud'))
    assert 'E: intent-filter ' in tile and 'E: action ' in tile
    attr(tile, 'name', '"android.service.quicksettings.action.QS_TILE"')
    assert 'BIND_QUICK_SETTINGS_TILE' not in badging.split('application-label:')[0]
    assert 'Landroid/service/quicksettings/TileService;' in tables['types']
    assert 'Lcom/nethud/app/MonitoringTile;' in tables['classes']
    assert 'Lcom/nethud/app/MonitoringControl;' in tables['classes']
    for method in ('onClick', 'onStartListening', 'onStopListening', 'onTileRemoved'):
        assert 'Lcom/nethud/app/MonitoringTile;::' + method in tables['defined_methods']
    assert 'Lcom/nethud/app/NetMonitor;::stopNow' in tables['defined_methods']
    for method in ('setLabel', 'setState', 'setSubtitle', 'updateTile'):
        assert 'Landroid/service/quicksettings/Tile;::' + method in tables['method_references'], method
    footer = 'Development' if dev else 'Release'
    for key, default, ru in [('footer_build', footer, footer), ('tile_on', 'On', 'Вкл.'),
                             ('tile_off', 'Off', 'Откл.')]:
        lines = resources.split(' string/' + key + '\n', 1)[1].splitlines()
        assert [line.strip() for line in lines[:2]] == [f'() "{default}"', f'(ru) "{ru}"'], key
    assert 'Paused · Resume' in resources and 'Пауза · Продолжить' in resources
    attr(receiver, 'enabled', 'true')
    assert 'android.intent.action.MAIN' in activity and 'android.intent.category.LAUNCHER' in activity
    for action in ('LOCKED_BOOT_COMPLETED', 'BOOT_COMPLETED'):
        assert 'android.intent.action.' + action in receiver

    for key in ('app_name', 'notification_title', 'overlay_settings_error_message'):
        block = resources.split(' string/' + key + '\n', 1)[1].splitlines()
        for line, locale in zip(block[:2], ('()', '(ru)')):
            assert line.strip().startswith(locale + ' "')
            if key == 'overlay_settings_error_message':
                assert line.count(label) == 2 and '→ ' + label + ' →' in line
            else:
                assert line.strip() == f'{locale} "{label}"'
        assert len(block) >= 2
    assert 'Lcom/nethud/app/R$string;' in tables['classes']
    assert not any(c.startswith('Lcom/nethud/app/dev/') for c in tables['classes'])
    ref('drawable/ic_stat_nethud')
    assert 'res/drawable/ic_stat_nethud.xml' in files
    assert 'ic_stat_nethud' in tables['strings'] and 'drawable' in tables['strings']
    assert 'Lcom/nethud/app/OverlayService;::notificationIconResId' in tables['defined_methods']
    for method in ('Landroid/content/res/Resources;::getIdentifier',
                   'Lcom/nethud/app/OverlayService;::getPackageName',
                   'Lcom/nethud/app/MainActivity;::getPackageName'):
        assert method in tables['method_references']
    if dev:
        def xml(path):
            assert path in files
            return run(Path(path).stem, ['aapt2','dump','xmltree',apk,'--file',path])
        launcher = xml('res/mipmap-anydpi-v26/ic_launcher_dev.xml')
        layers = xml('res/drawable/ic_dev_foreground.xml')
        badge = xml('res/drawable/ic_dev_badge.xml')
        assert 'E: adaptive-icon ' in launcher and 'E: layer-list ' in layers
        assert 'E: vector ' in badge and badge.count('E: path ') == 4
        for tree, expected in [(launcher, ['color/ic_launcher_bg', 'drawable/ic_dev_foreground']),
                               (layers, ['mipmap/ic_launcher_fg', 'drawable/ic_dev_badge'])]:
            assert re.findall(r':drawable\(0x[0-9a-f]+\)=(@0x[0-9a-f]+)', tree) == list(map(ref, expected))
    else:
        for marker in ('ic_launcher_dev', 'ic_dev_foreground', 'ic_dev_badge', 'NetHUD DEV'):
            assert marker not in resources and not any(marker in path for path in files)
            assert not any(marker in value for value in tables['strings'])
    return dict(package=package, label=label, icon=icon, round_icon=round_icon,
                tile_component=package + "/" + tile_class, tile_label=label,
                component_resolution='PASS', notification_drawable='PASS', debuggable=dev)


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
        assert 'Verified using v1 scheme (JAR signing): false' in signature
        assert 'Verified using v2 scheme (APK Signature Scheme v2): false' in signature
        resources = run('resources', ['aapt2','dump','resources',apk])
        manifest = run('manifest', ['aapt2','dump','xmltree',apk,'--file','AndroidManifest.xml'])
        badging = run('badging', ['aapt2','dump','badging',apk])
        identity = signer_identity(signature, variant)
        identity.update(check_identity(variant, badging, manifest, resources, files, tables, run, apk))
        assert "versionCode='606'" in badging and "versionName='0.6.6'" in badging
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
        for name in ['UpdateActivity', 'UpdateBridge', 'UpdateAppearance']:
            assert 'Lcom/nethud/app/'+name+';' in tables['classes']
        if variant == 'release':
            for name in ['UpdateCore', 'UpdateJob', 'UpdateResultReceiver', 'UpdateSessionWriter', 'UpdateFlow']:
                assert 'Lcom/nethud/app/'+name+';' in tables['classes']
            assert 'Lcom/nethud/app/DevUpdateModel;' not in tables['classes']
            assert 'Landroid/content/pm/PackageInstaller$Session;::commit' in tables['method_references']
        else:
            for name in ['UpdateCore', 'UpdateJob', 'UpdateResultReceiver', 'UpdateSessionWriter', 'UpdateFlow']:
                assert 'Lcom/nethud/app/'+name+';' not in tables['classes']
            assert 'Lcom/nethud/app/DevUpdateModel;' in tables['classes']
            assert not any('Landroid/content/pm/PackageInstaller' in x for x in tables['types'])
        if variant == 'release':
            hits = {key: [v for v in values if FORBIDDEN.search(v)] for key,values in tables.items()}
            assert not any(hits.values()), hits
            for dev_only in ('DevInstallReport', 'InstallTimeline', 'DevUpdateActionPlan'):
                assert not any(dev_only in value for values in tables.values() for value in values), dev_only
            assert not FORBIDDEN.search(resources)
            assert not any(FORBIDDEN.search(name) for name in files)
            assert re.search(r':debuggable\(0x0101000f\)=false\b', manifest), manifest
            assert 'Landroid/util/Log;::i' not in tables['method_references']
        else:
            for dev_only in ('DevInstallReport', 'InstallTimeline'):
                assert 'Lcom/nethud/app/'+dev_only+';' in tables['classes']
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
                  version_metadata='0.6.6 / 606', localized_version_format='PASS',
                  post_notifications_manifest_and_dex='PASS',
                  direct_dex_inspection='PASS', user_diagnostics_cpu_warnings_errors='PASS',
                  simulator='ABSENT' if variant=='release' else '12 scenarios, 5 injections, full UI present',
                  periodic_perf='ABSENT' if variant=='release' else 'PRESENT')
    result.update(identity)
    return result, tables


if __name__ == '__main__':
    if not __debug__:
        sys.exit("verification requires Python assertions")
    dev, release, folder = map(Path, sys.argv[1:])
    folder.mkdir(parents=True,exist_ok=True)
    results = {}; tables = {}
    for variant, apk in [('development',dev),('release',release)]:
        results[variant], tables[variant] = verify(apk, variant, folder)
    check_pair(results['development'], results['release'])
    results['delta'] = {'apk_bytes_removed':results['development']['bytes']-results['release']['bytes'],
                        'dex_classes_removed':results['development']['dex_classes']-results['release']['dex_classes']}
    for key in ['classes','fields','defined_methods','strings']:
        removed = sorted(set(tables['development'][key])-set(tables['release'][key]))
        (folder/('removed-'+key+'.json')).write_text(json.dumps(removed,ensure_ascii=False,indent=2)+'\n')
    (folder/'apk-validation.json').write_text(json.dumps(results,indent=2)+'\n')
    print(json.dumps(results,indent=2))
