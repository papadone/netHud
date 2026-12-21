#!/usr/bin/env python3
"""Exercise production update lifecycle decisions and check Android entrypoint wiring."""
import os,pathlib,subprocess,tempfile
root=pathlib.Path(__file__).resolve().parents[1]
jdk=pathlib.Path(os.environ['NETHUD_JDK'])/'bin'
release=root/'variants/release/src/com/nethud/app'
bridge=(release/'UpdateBridge.java').read_text();activity=(release/'UpdateActivity.java').read_text()
core=(release/'UpdateCore.java').read_text();job=(release/'UpdateJob.java').read_text()
startup=bridge.split('static void startup(Activity a)',1)[1].split('static void observe',1)[0]
assert startup.index('UpdateCore.reconcile(a)')<startup.index('UpdateCore.resumePermission(a)')<startup.index('UpdateCore.startup(a)')
resume=activity.split('protected void onResume()',1)[1].split('protected void onDestroy()',1)[0]
assert resume.index('UpdateCore.reconcile(this)')<resume.index('UpdateCore.resumePermission(this)')<resume.index('UpdateCore.startup(this)')
assert 'running.stop()' in job.split('onStopJob',1)[1]
assert 'handle.apply(' in core and 'handle.stopped()' in core
assert core.count('finishOperation(')>=4  # helper plus three worker finally blocks
with tempfile.TemporaryDirectory(prefix='nethud-update-flow-') as tmp:
    subprocess.run([jdk/'javac','--release','11','-d',tmp,
        release/'UpdateFlow.java',root/'test/UpdateFlowSuite.java'],check=True)
    subprocess.run([jdk/'java','-cp',tmp,'com.nethud.app.UpdateFlowSuite'],check=True)
