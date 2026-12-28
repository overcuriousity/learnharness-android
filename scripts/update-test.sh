#!/bin/bash
# Builds two releases with a throwaway key and installs one over the other on
# a running emulator, the way Obtainium updates the app.
set -euo pipefail
work=$(mktemp -d)
export LH_KEYSTORE_FILE=$work/key.jks LH_KEYSTORE_PASSWORD=throwaway LH_KEY_ALIAS=key LH_KEY_PASSWORD=throwaway
keytool -genkeypair -keystore "$LH_KEYSTORE_FILE" -storepass throwaway -alias key -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Throwaway"
app=io.github.overcuriousity.learnharness
key=
for version in "0.1.0 100" "0.1.1 101"; do
	read -r name code <<< "$version"
	./gradlew -q --no-configuration-cache assembleRelease "-PappVersionName=$name" "-PappVersionCode=$code"
	apk=app/build/outputs/apk/release/app-release.apk
	key=$(scripts/check-apk.sh $apk "$name" "$code" "$key")
	adb install -r $apk
	adb shell dumpsys package $app | grep -q "versionCode=$code " || { echo "FAIL: $name is not installed"; exit 1; }
	adb shell am start -W -n $app/.MainActivity | grep -q "Status: ok" || { echo "FAIL: $name does not start"; exit 1; }
done
echo "ok   0.1.1 installs over 0.1.0 and starts"
