#!/bin/bash
# Prints version name and code for a release tag: v1.2.3 -> "1.2.3 10203".
# usage: version.sh TAG [CODE OF THE LAST RELEASE]
set -euo pipefail
number='(0|[1-9][0-9]*)'
if ! [[ "${1-}" =~ ^v$number\.$number\.$number$ ]]; then
	echo "The tag has to look like v1.2.3, not \"${1-}\"." >&2
	exit 1
fi
major=${BASH_REMATCH[1]} minor=${BASH_REMATCH[2]} patch=${BASH_REMATCH[3]}
# Android allows no code above 2100000000.
if [ ${#major} -gt 5 ] || [ ${#minor} -gt 2 ] || [ ${#patch} -gt 2 ]; then
	echo "$1: the second and third number go up to 99." >&2
	exit 1
fi
code=$((major * 10000 + minor * 100 + patch))
last=${2:-0}
if ! [[ "$last" =~ ^[0-9]+$ ]] || [ "$code" -le "$last" ]; then
	echo "$1 has the number $code, which is not higher than the last release's $last." >&2
	exit 1
fi
echo "$major.$minor.$patch $code"
