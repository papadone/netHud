#!/usr/bin/env python3
"""Run the production release policy class against positive and hostile fixtures."""
import os, pathlib, subprocess, tempfile
root=pathlib.Path(__file__).resolve().parents[1]
jdk=pathlib.Path(os.environ['NETHUD_JDK'])/'bin'
with tempfile.TemporaryDirectory(prefix='nethud-update-rules-') as tmp:
    subprocess.run([jdk/'javac','--release','11','-d',tmp,
        root/'variants/release/src/com/nethud/app/UpdateRules.java',root/'test/UpdateRulesSuite.java'],check=True)
    subprocess.run([jdk/'java','-cp',tmp,'com.nethud.app.UpdateRulesSuite'],check=True)
