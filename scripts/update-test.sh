#!/bin/bash
# Builds two releases with a throwaway key and installs one over the other on
# a running emulator, the way Obtainium updates the app.
set -euo pipefail
work=$(mktemp -d)
export LH_KEYSTORE_FILE=$work/key.jks LH_KEYSTORE_PASSWORD=throwaway LH_KEY_ALIAS=key LH_KEY_PASSWORD=throwaway
keytool -genkeypair -keystore "$LH_KEYSTORE_FILE" -storepass throwaway -alias key -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Throwaway"
app=io.github.overcuriousity.learnharness
last=()
for version in "0.1.0 100" "0.1.1 101"; do
	read -r name code <<< "$version"
	./gradlew -q --no-configuration-cache assembleRelease "-PappVersionName=$name" "-PappVersionCode=$code"
	apk=app/build/outputs/apk/release/app-release.apk
	scripts/check-apk.sh $apk "$name" "$code" "${last[@]}"
	last=("$work/$name.apk")
	cp $apk "${last[0]}"
	adb install -r $apk
	adb shell dumpsys package $app | grep -q "versionCode=$code " || { echo "FAIL: $name is not installed"; exit 1; }
	adb shell am start -W -n $app/.MainActivity | grep -q "Status: ok" || { echo "FAIL: $name does not start"; exit 1; }
done
echo "ok   0.1.1 installs over 0.1.0 and starts"

refuses() { if scripts/check-apk.sh "$@" 2> /dev/null; then echo "FAIL: check-apk.sh accepts $*"; exit 1; fi; }
new=$work/0.1.1.apk
refuses "$new" 0.1.2 101
refuses "$new" 0.1.1 102
refuses app/build/outputs/apk/debug/app-debug.apk 0.0.0 1
echo "not an app" > "$work/broken.apk"
refuses "$new" 0.1.1 101 "$work/broken.apk"
refuses "$new" 0.1.1 101 ""
keytool -genkeypair -keystore "$work/other.jks" -storepass throwaway -alias key -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Other"
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
"$tools/apksigner" sign --ks "$work/other.jks" --ks-pass pass:throwaway --out "$work/other.apk" "$new"
refuses "$work/other.apk" 0.1.1 101 "$new"
echo "ok   wrong versions, keys and broken files are refused"
