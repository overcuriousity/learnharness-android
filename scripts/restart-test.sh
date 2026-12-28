#!/bin/bash
# "Forget login" and "Forget certificate" must end the app's process, because
# the web view keeps both in memory. A test inside that process can't check
# this, so this script does it from outside, on a running emulator with the
# debug app installed.
set -euo pipefail
app=io.github.overcuriousity.learnharness.debug
code=io.github.overcuriousity.learnharness

adb root > /dev/null
adb wait-for-device

screen() { adb exec-out uiautomator dump /dev/tty 2> /dev/null; }

# Taps the middle of the element with this text.
tap() {
	for _ in $(seq 20); do
		bounds=$(screen | grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]*\"" | grep -oE '[0-9]+' | tail -4 | tr '\n' ' ') || true
		if [ -n "$bounds" ]; then
			read -r left top right bottom <<< "$bounds"
			adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
			return
		fi
		sleep 1
	done
	echo "\"$1\" is not on the screen"; screen; exit 1
}

for what in "login" "certificate"; do
	adb shell am force-stop $app
	adb shell "mkdir -p /data/data/$app/shared_prefs"
	settings='<map><string name="host">localhost</string><int name="port" value="1" /><string name="certificate">AA</string></map>'
	owner=$(adb shell stat -c %u:%g /data/data/$app | tr -d '\r')
	adb shell "echo '$settings' > /data/data/$app/shared_prefs/settings.xml; echo '<map><string name=\"login\">AAAA</string></map>' > /data/data/$app/shared_prefs/login.xml; chown -R $owner /data/data/$app/shared_prefs; restorecon -R /data/data/$app"
	adb shell am start -W -n $app/$code.MainActivity > /dev/null
	tap "App settings"
	before=$(adb shell pidof $app)
	tap "Forget $what"
	for _ in $(seq 20); do
		after=$(adb shell pidof $app || true)
		if [ -n "$after" ] && [ "$after" != "$before" ] && adb shell dumpsys activity activities | grep -q "ResumedActivity.*$app/$code.MainActivity"; then break; fi
		after=
		sleep 1
	done
	[ -n "$after" ] || { echo "FAIL: forgetting the $what did not restart the app"; exit 1; }
	if [ $what = login ]; then file=login.xml; else file=settings.xml; fi
	if adb shell cat /data/data/$app/shared_prefs/$file | grep -q "name=\"$what\""; then echo "FAIL: the $what is still stored"; exit 1; fi
	echo "ok   forgetting the $what"
done
