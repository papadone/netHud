"""Run the production DEV installation timeline against 16 JVM cases."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
jdk = Path(os.environ.get('NETHUD_JDK') or os.environ.get('JAVA_HOME') or '/usr') / 'bin'
with tempfile.TemporaryDirectory(prefix='nethud-install-timeline-') as work:
    subprocess.run([jdk / 'javac', '--release', '11', '-d', work,
                    root / 'variants/development/src/com/nethud/app/InstallTimeline.java',
                    root / 'test/InstallTimelineSuite.java'], check=True)
    subprocess.run([jdk / 'java', '-cp', work, 'com.nethud.app.InstallTimelineSuite'], check=True)
