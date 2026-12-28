#!/usr/bin/env python3
"""Prints which device tests ran and why the failed ones failed, so the CI log is enough."""
import glob
import xml.etree.ElementTree as ET

for path in glob.glob("app/build/outputs/androidTest-results/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        failure = case.find("failure")
        name = f"{case.get('classname').rsplit('.', 1)[-1]}.{case.get('name')}"
        print(f"{'FAIL' if failure is not None else 'ok  '} {name} ({float(case.get('time')):.1f} s)")
        if failure is not None:
            print("     " + "\n     ".join((failure.text or "").splitlines()[:12]))
