"""Run the production gesture classifier and check Android routing call sites."""
from pathlib import Path
import os
import subprocess
import tempfile
import shutil

root = Path(__file__).resolve().parents[1]
dashboard = (root / "src/com/nethud/app/DashboardView.java").read_text()
sheet = (root / "src/com/nethud/app/UpdateSheetHost.java").read_text()
release = (root / "variants/release/src/com/nethud/app/UpdateActivity.java").read_text()
assert "private final class SettingsTouchPanel extends LinearLayout" in dashboard
assert "private final class SheetPanel extends LinearLayout" in sheet
assert "event.getRawX()" in dashboard and "event.getRawY()" in dashboard
assert "event.getRawX()" in sheet and "event.getRawY()" in sheet
assert "return move(event);" in dashboard  # first intercepted MOVE is processed
assert "rowView.setOnClickListener(v -> trailing.performClick())" not in dashboard
assert "permRow.setOnClickListener" not in dashboard
assert "auto.setText(" not in release and "auto.setContentDescription(enabledLabel)" in release
assert "bottomGestureCatcher.setOnTouchListener" in dashboard
assert "dUp.setOnTouchListener(this)" in dashboard

with tempfile.TemporaryDirectory(prefix="nethud-gestures-") as temp:
    src = root / "src/com/nethud/app/PanelGesture.java"
    suite = root / "test/PanelGestureSuite.java"
    configured = os.environ.get("NETHUD_JDK") or os.environ.get("JAVA_HOME")
    compiler = shutil.which("javac")
    assert configured or compiler, "JDK 17 required"
    jdk = Path(configured) if configured else Path(compiler).resolve().parents[1]
    subprocess.run([str(jdk / "bin/javac"), "--release", "11", "-d", temp, str(src), str(suite)], check=True)
    subprocess.run([str(jdk / "bin/java"), "-cp", temp, "com.nethud.app.PanelGestureSuite"], check=True)
