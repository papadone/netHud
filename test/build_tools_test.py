#!/usr/bin/env python3
"""Offline checks for source exclusion and publication write-failure handling."""
import hashlib
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
import publish_build
import source_sets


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
