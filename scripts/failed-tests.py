#!/usr/bin/env python3
"""Prints which device tests ran and why the failed ones failed, so the CI log is enough."""
import glob
import re
import xml.etree.ElementTree as ET

try:
    log = open("logcat.txt", errors="replace").read().splitlines()
except FileNotFoundError:
    log = []
telling = re.compile(r"learnharness|chromium|ActivityTaskManager|ImeTracker|InputDispatcher|AndroidRuntime")
noise = re.compile(r"InputMethodService|WindowManager|TestRunner: \s")


def device_log(test):
    """What the device wrote while [test] ran."""
    running = False
    for line in log:
        if "TestRunner: started: " + test + "(" in line:
            running = True
        if running and telling.search(line) and not noise.search(line):
            yield line[:260]
        if "TestRunner: finished: " + test + "(" in line:
            running = False


for path in glob.glob("app/build/outputs/androidTest-results/**/*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        failure = case.find("failure")
        name = f"{case.get('classname').rsplit('.', 1)[-1]}.{case.get('name')}"
        print(f"{'FAIL' if failure is not None else 'ok  '} {name} ({float(case.get('time')):.1f} s)")
        if failure is not None:
            print("     " + "\n     ".join((failure.text or "").splitlines()[:12]))
            for line in list(device_log(case.get("name")))[-40:]:
                print("     | " + line)
