#!/usr/bin/env python3
"""Exercise production session transfer and DEV state machine on controlled JVM fakes."""
import os,pathlib,subprocess,tempfile
root=pathlib.Path(__file__).resolve().parents[1];jdk=pathlib.Path(os.environ['NETHUD_JDK'])/'bin'
with tempfile.TemporaryDirectory(prefix='nethud-update-install-') as tmp:
    subprocess.run([jdk/'javac','--release','11','-d',tmp,
        root/'variants/release/src/com/nethud/app/UpdateSessionWriter.java',
        root/'variants/development/src/com/nethud/app/DevUpdateModel.java',
        root/'test/UpdateInstallSuite.java'],check=True)
    subprocess.run([jdk/'java','-cp',tmp,'com.nethud.app.UpdateInstallSuite'],check=True)
