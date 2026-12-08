#!/usr/bin/env python3
"""Source wiring contracts complement production-helper runtime tests and binary APK checks.
Select NETHUD_APP_SOURCE_ROOT for the unchanged-input RED reproduction.
"""
import os, unittest, xml.etree.ElementTree as ET
from pathlib import Path
ROOT=Path(os.environ.get('NETHUD_APP_SOURCE_ROOT',Path(__file__).resolve().parents[1]))
class Contracts(unittest.TestCase):
    def test_version_locales(self):
        for folder in ['values','values-ru']:
            with self.subTest(locale=folder):
                strings={e.attrib['name']:e.text for e in ET.parse(ROOT/'res'/folder/'strings.xml').getroot() if e.tag=='string'}
                self.assertIn('%1$s',strings['footer_version'])
                self.assertNotIn('1.0',strings['footer_version'])
    def test_version_wiring(self):
        self.assertIn('AppVersion.label(uiContext)',(ROOT/'src/com/nethud/app/DashboardView.java').read_text())
    def test_apk_version_metadata(self):
        attrs=ET.parse(ROOT/'AndroidManifest.xml').getroot().attrib
        ns='{http://schemas.android.com/apk/res/android}'
        self.assertEqual(attrs[ns+'versionName'],'0.6.5')
        self.assertEqual(attrs[ns+'versionCode'],'605')
    def test_notification_declaration(self):
        names=[e.attrib['{http://schemas.android.com/apk/res/android}name'] for e in ET.parse(ROOT/'AndroidManifest.xml').getroot().findall('uses-permission')]
        self.assertEqual(names.count('android.permission.POST_NOTIFICATIONS'),1)
    def test_notification_wiring(self):
        main=(ROOT/'src/com/nethud/app/MainActivity.java').read_text()
        resume=main[main.index('protected void onResume()'):main.index('public void requestOverlayPermission()')]
        self.assertIn('NotificationPermission.requestOnce(this)',resume)
        self.assertLess(resume.index('startHudServiceIfAllowed();'),resume.index('NotificationPermission.requestOnce(this)'))
        for name in ['OverlayService','BootReceiver','NetMonitor']:
            self.assertNotIn('POST_NOTIFICATIONS',(ROOT/f'src/com/nethud/app/{name}.java').read_text())
if __name__=='__main__':unittest.main()
