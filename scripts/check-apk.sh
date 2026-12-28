#!/bin/bash
# Fails unless an APK is what a release should be: signed with a key of one's
# own, and with the right ID, version name and code.
# usage: check-apk.sh APK NAME CODE [APK OF THE LAST RELEASE]
set -euo pipefail
tools=$(ls -d "${ANDROID_HOME:?}"/build-tools/* | sort -V | tail -1)

fail() { echo "$1" >&2; exit 1; }

# Prints the fingerprint of the key an APK is signed with.
key_of() {
	local signer key
	signer=$("$tools/apksigner" verify --print-certs "$1") || fail "$1 is not signed."
	if grep -q "CN=Android Debug" <<< "$signer"; then fail "$1 is signed with the debug key."; fi
	key=$(sed -n 's/.*certificate SHA-256 digest: //p' <<< "$signer")
	[[ "$key" =~ ^[0-9a-f]{64}$ ]] || fail "$1 is not signed with exactly one key."
	echo "$key"
}

key=$(key_of "$1")
if [ $# -gt 3 ]; then
	last=$(key_of "$4")
	[ "$key" = "$last" ] || fail "$1 is signed with another key than $4, so it can't be installed over it."
fi

package=$("$tools/aapt2" dump badging "$1" | sed -n 1p)
wanted="package: name='io.github.overcuriousity.learnharness' versionCode='$3' versionName='$2' "
if [[ "$package" != "$wanted"* ]]; then fail "$1 is $package, not $wanted"; fi
