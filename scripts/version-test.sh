#!/bin/bash
# Tests scripts/version.sh.
cd "$(dirname "$0")" || exit 1
failed=0
expect() {
	local wanted=$1 actual
	shift
	actual=$(./version.sh "$@" 2> /dev/null) || actual="refused"
	if [ "$actual" != "$wanted" ]; then echo "FAIL version.sh $*: \"$actual\", not \"$wanted\""; failed=1; fi
}
expect "1.2.3 10203" v1.2.3
expect "0.1.0 100" v0.1.0
expect "1.0.8 10008" v1.0.8
expect "12.99.99 129999" v12.99.99
expect "1.2.4 10204" v1.2.4 10203
for tag in 1.2.3 v1.2 v1.2.3-beta v1.100.0 v1.0.100 v01.2.3 v1.02.3 v0.0.0 v1.2.3.4 "v1.2.3 " "" v99999999.0.0; do expect refused "$tag"; done
expect refused v1.2.3 10203
expect refused v1.2.2 10203
expect refused v1.2.3 x
[ $failed = 0 ] && echo "version.sh is right."
exit $failed
