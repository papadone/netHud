#!/usr/bin/env python3
"""Offline checks for source exclusion and publication write-failure handling."""
import hashlib
import os
from pathlib import Path
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
import publish_build
import source_sets
import verify_variants


class SourceSelection(unittest.TestCase):
    def test_selects_regions_and_keeps_line_numbers(self):
        source = 'common\n// #if DEVELOPMENT\ndev\n// #if DEVELOPMENT\nnested\n// #endif\n// #endif\ntail\n'
        self.assertEqual(source_sets.project(source, False, 'NetMonitor.java'), 'common\n\n\n\n\n\n\n'+'tail\n')
        self.assertEqual(source_sets.project(source, True, 'NetMonitor.java').split(), ['common', 'dev', 'nested', 'tail'])

    def test_bad_directives_fail_closed(self):
        for source in ['// #endif\n', '// #if DEVELOPMENT\n', '// #if RELEASE\n', '// #else\n']:
            with self.assertRaises(ValueError):
                source_sets.project(source, False, 'NetMonitor.java')
        with self.assertRaises(ValueError):
            source_sets.project('// #if DEVELOPMENT\n// #endif\n', True, 'MonitoringCore.java')

    def test_release_inputs_have_no_development_identifiers(self):
        import re
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            for variant in ['development', 'release']:
                source_sets.prepare(ROOT, variant, root / variant)
            release = root / 'release'
            forbidden = re.compile(r'Simulat|simInject|simSheet|sim_scenario|sim_inject|sim_mode|NetHUD-PERF|perfLogCounter')
            for path in release.rglob('*'):
                if path.suffix in ('.java', '.xml'):
                    self.assertIsNone(forbidden.search(path.read_text()), str(path))
            self.assertFalse(list((release/'src').rglob('Simulation*.java')))
            self.assertEqual(len(list((root/'development/src').rglob('Simulation*.java'))), 3)
            self.assertIn('android:debuggable="false"', (release/'AndroidManifest.xml').read_text())
            self.assertIn('android:debuggable="true"', (root/'development/AndroidManifest.xml').read_text())

    def test_variant_identities(self):
        android = '{http://schemas.android.com/apk/res/android}'
        with tempfile.TemporaryDirectory() as work:
            for variant in ('development', 'release'):
                dev = variant == 'development'
                out = Path(work) / variant
                source_sets.prepare(ROOT, variant, out)
                manifest = ET.parse(out/'AndroidManifest.xml').getroot()
                package = manifest.attrib['package']
                self.assertEqual(package, 'com.nethud.app.dev' if dev else 'com.nethud.app')
                app = manifest.find('application')
                self.assertEqual(app.attrib[android+'icon'], '@mipmap/ic_launcher_dev' if dev else '@mipmap/ic_launcher')
                self.assertEqual(app.attrib[android+'roundIcon'], '@mipmap/ic_launcher_dev' if dev else '@mipmap/ic_launcher_round')
                for kind, name in [('activity', 'MainActivity'), ('service', 'OverlayService'), ('receiver', 'BootReceiver')]:
                    matches = [node for node in app.findall(kind)
                               if node.attrib[android+'name'].split('.')[-1] == name]
                    self.assertEqual(len(matches), 1)
                    actual = matches[0].attrib[android+'name']
                    self.assertEqual(package + actual if actual.startswith('.') else actual, 'com.nethud.app.' + name)
                for name in ('ic_dev_badge', 'ic_dev_foreground', 'ic_launcher_dev'):
                    self.assertEqual(len(list((out/'res').rglob(name+'.xml'))), int(dev))
                for locale in ('values', 'values-ru'):
                    rel = Path('res') / locale / 'strings.xml'
                    expected = ET.parse(ROOT/rel)
                    if dev:
                        for key in ('app_name', 'notification_title', 'overlay_settings_error_message'):
                            item = expected.find(f"string[@name='{key}']")
                            item.text = item.text.replace('NetHUD', 'NetHUD DEV')
                        expected.find("string[@name='footer_build']").text = 'Development'
                    actual = ET.parse(out/rel)
                    self.assertEqual(actual.find("string[@name='footer_build']").text,
                                     'Development' if dev else 'Release')
                    labels = ('Вкл.', 'Откл.') if locale == 'values-ru' else ('On', 'Off')
                    for key, label in zip(('tile_on', 'tile_off'), labels):
                        self.assertEqual(actual.find(f"string[@name='{key}']").text, label)
                    self.assertEqual(ET.tostring(expected.getroot()), ET.tostring(actual.getroot()))
                if not dev:
                    for original in [ROOT/'AndroidManifest.xml', *(ROOT/'res').rglob('*')]:
                        if original.is_file():
                            self.assertEqual(original.read_bytes(), (out/original.relative_to(ROOT)).read_bytes())

    def test_tile_components(self):
        android = '{http://schemas.android.com/apk/res/android}'
        components = set()
        with tempfile.TemporaryDirectory() as work:
            for variant in ('development', 'release'):
                out = Path(work)/variant
                source_sets.prepare(ROOT, variant, out)
                tree = ET.parse(out/'AndroidManifest.xml').getroot()
                package = tree.attrib['package']
                services = tree.findall('application/service')
                self.assertEqual(len(services), 2 if variant == 'development' else 3)
                tile = next(s for s in services if s.attrib[android+'name'].endswith('MonitoringTile'))
                name = tile.attrib[android+'name']
                resolved = package + name if name.startswith('.') else name
                self.assertEqual(resolved, 'com.nethud.app.MonitoringTile')
                components.add((package, resolved))
                self.assertEqual(tile.attrib[android+'exported'], 'true')
                self.assertEqual(tile.attrib[android+'permission'], 'android.permission.BIND_QUICK_SETTINGS_TILE')
                self.assertEqual(tile.attrib[android+'label'], '@string/app_name')
                self.assertEqual(tile.attrib[android+'icon'], '@drawable/ic_stat_nethud')
                self.assertEqual(tile.find('intent-filter/action').attrib[android+'name'],
                                 'android.service.quicksettings.action.QS_TILE')
                for locale in ('values', 'values-ru'):
                    strings = ET.parse(out/'res'/locale/'strings.xml')
                    self.assertEqual(strings.find("string[@name='app_name']").text,
                                     'NetHUD DEV' if variant == 'development' else 'NetHUD')
            self.assertEqual(len(components), 2)

    def test_signer_pins_and_distinct_keys(self):
        signature = ('Number of signers: 1\nSigner #1 certificate SHA-256 digest: ' + 'a'*64 +
                     '\nSigner #1 public key SHA-256 digest: ' + 'b'*64 + '\n')
        with patch.dict(os.environ, NETHUD_DEV_CERT_SHA256='a'*64, NETHUD_RELEASE_CERT_SHA256='c'*64):
            dev = verify_variants.signer_identity(signature, 'development')
            with self.assertRaises(AssertionError):
                verify_variants.signer_identity(signature, 'release')
            for key in dev:
                with self.assertRaises(AssertionError):
                    verify_variants.check_pair(dev, {**dev, key: 'd'*64})
            verify_variants.check_pair(dev, dict(certificate_sha256='c'*64, public_key_sha256='d'*64))


class Publication(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.folder = Path(self.temp.name)
        self.apk = self.folder / 'input.apk'
        self.apk.write_bytes(b'old verified APK')
        self.output = self.folder/'output'
        self.output.mkdir()

    def publish(self, variant='dev'):
        publish_build.publish(self.apk, self.output, variant)

    def pair(self, variant='dev'):
        return [(self.output / ('NetHUD-'+variant+'.apk'+suffix)).read_bytes() for suffix in ['', '.sha256']]

    def test_success_and_variants_do_not_overwrite(self):
        self.publish()
        old = self.pair()
        self.apk.write_bytes(b'release')
        self.publish('release')
        self.assertEqual(self.pair(), old)
        self.apk.write_bytes(b'new dev')
        self.publish()
        self.assertEqual(self.pair('release')[0], b'release')
        self.assertEqual(self.pair()[1], (hashlib.sha256(b'new dev').hexdigest()+'  NetHUD-dev.apk\n').encode())
        self.assertEqual(len(list(self.output.glob('.dev-build.*'))), 1)

    def test_versioned_outputs_and_checksums_survive_next_version(self):
        publish_build.publish(self.apk, self.output, 'dev', '0.6.4')
        path = self.output/'NetHUD-0.6.4-dev.apk'
        self.assertEqual(path.read_bytes(), self.apk.read_bytes())
        expected = hashlib.sha256(self.apk.read_bytes()).hexdigest()+'  NetHUD-0.6.4-dev.apk\n'
        self.assertEqual((self.output/'NetHUD-0.6.4-dev.apk.sha256').read_text(), expected)
        self.apk.write_bytes(b'next version')
        publish_build.publish(self.apk, self.output, 'dev', '0.6.5')
        self.assertEqual(path.read_bytes(), b'old verified APK')
        self.assertEqual((self.output/'NetHUD-0.6.5-dev.apk').read_bytes(), b'next version')
        publish_build.publish(self.apk, self.output, 'release', '0.6.4')
        self.assertEqual((self.output/'NetHUD-0.6.4-release.apk').read_bytes(), b'next version')

    def test_version_is_not_a_path(self):
        for version in ['../bad', '', '0/6/4']:
            with self.assertRaises(ValueError):
                publish_build.publish(self.apk, self.output, 'dev', version)
        self.assertEqual(list(self.output.iterdir()), [])

    def check_failure(self, target, side_effect, initial=True):
        if initial:
            self.publish()
            old = self.pair()
            pointer = os.readlink(self.output/'.dev-current')
        self.apk.write_bytes(b'new result')
        with patch(target, side_effect=side_effect, autospec=True):
            with self.assertRaises(OSError):
                self.publish()
        if initial:
            self.assertEqual(self.pair(), old)
            self.assertEqual(os.readlink(self.output/'.dev-current'), pointer)
            self.assertEqual(len(list(self.output.glob('.dev-build.*'))), 1)
        else:
            self.assertFalse(os.path.lexists(self.output/'NetHUD-dev.apk'))
            self.assertFalse(os.path.lexists(self.output/'NetHUD-dev.apk.sha256'))
            self.assertFalse(list(self.output.glob('.dev-build.*')))

    def test_copy_failure_preserves_old_pair(self):
        self.check_failure('publish_build.shutil.copyfile', OSError('ENOSPC copy'))

    def test_checksum_write_failure_preserves_old_pair(self):
        original = Path.open
        def fail(path, *args, **kwargs):
            if path.name.endswith('.sha256') and args and args[0] == 'x':
                raise OSError('ENOSPC checksum')
            return original(path, *args, **kwargs)
        self.check_failure('publish_build.Path.open', fail)

    def test_fsync_failure_preserves_old_pair(self):
        self.check_failure('publish_build.os.fsync', OSError('EIO fsync'))

    def test_commit_failure_preserves_old_pair(self):
        self.check_failure('publish_build.os.replace', OSError('EACCES commit'))

    def test_first_publication_commit_failure_removes_links(self):
        self.check_failure('publish_build.os.replace', OSError('EACCES commit'), False)

    def test_first_publication_second_symlink_failure(self):
        original = Path.symlink_to
        def fail(path, *args, **kwargs):
            if path.name.endswith('.sha256'):
                raise OSError('EACCES checksum link')
            return original(path, *args, **kwargs)
        self.check_failure('publish_build.Path.symlink_to', fail, False)

    def test_unmanaged_output_refused(self):
        path = self.output/'NetHUD-dev.apk.sha256'
        path.mkdir()
        with self.assertRaises(ValueError):
            self.publish()
        self.assertTrue(path.is_dir())
        self.assertFalse(os.path.lexists(self.output/'NetHUD-dev.apk'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
