#!/bin/bash
# Fails unless an APK is what a release should be: signed with a key of one's
# own, and with the right ID, version name and code.
# usage: check-apk.sh APK NAME CODE [FINGERPRINT OF THE LAST RELEASE'S KEY]
set -euo pipefail
tools=$(ls -d "${ANDROID_HOME:?}"/build-tools/* | sort -V | tail -1)

signer=$("$tools/apksigner" verify --print-certs "$1") || { echo "$1 is not signed."; exit 1; }
if grep -q "CN=Android Debug" <<< "$signer"; then echo "$1 is signed with the debug key."; exit 1; fi
key=$(sed -n 's/.*certificate SHA-256 digest: //p' <<< "$signer" | head -1)
if [ -n "${4-}" ] && [ "$key" != "$4" ]; then
	echo "$1 is signed with another key than the last release, so it can't be installed over it."
	exit 1
fi

package=$("$tools/aapt2" dump badging "$1" | sed -n 1p)
wanted="package: name='io.github.overcuriousity.learnharness' versionCode='$3' versionName='$2' "
if [[ "$package" != "$wanted"* ]]; then echo "$1 is $package, not $wanted"; exit 1; fi
echo "$key"
