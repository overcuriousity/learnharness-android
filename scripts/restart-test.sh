#!/bin/bash
# "Forget login", "Forget certificate" and saving another address must end the
# app's process, because the web view keeps logins, certificates and open
# connections in memory. A test inside that process can't check this, so this
# script does it from outside, on a running emulator with the debug app.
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

for what in "login" "certificate" "address"; do
	adb shell am force-stop $app
	adb shell "mkdir -p /data/data/$app/shared_prefs"
	settings='<map><string name="host">localhost</string><int name="port" value="1" /><string name="certificate">AA</string></map>'
	owner=$(adb shell stat -c %u:%g /data/data/$app | tr -d '\r')
	adb shell "echo '$settings' > /data/data/$app/shared_prefs/settings.xml; echo '<map><string name=\"login\">AAAA</string></map>' > /data/data/$app/shared_prefs/login.xml; chown -R $owner /data/data/$app/shared_prefs; restorecon -R /data/data/$app"
	adb shell am start -W -n $app/$code.MainActivity > /dev/null
	tap "App settings"
	before=$(adb shell pidof $app)
	if [ $what = address ]; then
		tap "localhost:1"
		adb shell input keyevent KEYCODE_MOVE_END
		adb shell input text 2
		tap "Save"
	else
		tap "Forget $what"
	fi
	for _ in $(seq 20); do
		after=$(adb shell pidof $app || true)
		if [ -n "$after" ] && [ "$after" != "$before" ] && adb shell dumpsys activity activities | grep -q "ResumedActivity.*$app/$code.MainActivity"; then break; fi
		after=
		sleep 1
	done
	[ -n "$after" ] || { echo "FAIL: the app did not restart ($what)"; exit 1; }
	stored=$(adb shell cat /data/data/$app/shared_prefs/settings.xml /data/data/$app/shared_prefs/login.xml)
	gone=$what
	if [ $what = address ]; then
		grep -q 'name="port" value="12"' <<< "$stored" || { echo "FAIL: the new address is not stored"; exit 1; }
		gone="login certificate"
	fi
	for each in $gone; do
		if grep -q "name=\"$each\"" <<< "$stored"; then echo "FAIL: the $each is still stored ($what)"; exit 1; fi
	done
	echo "ok   restarted, and gone: $gone"
done
