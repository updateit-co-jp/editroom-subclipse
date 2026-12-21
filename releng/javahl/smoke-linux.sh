#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

# Preflight for already-built JavaHL files. Does not download or install anything.

set -euo pipefail

https=false
if [[ $# == 5 && $5 == --https ]]; then
    https=true
    set -- "$1" "$2" "$3" "$4"
fi
if [[ $# != 4 || ! "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Usage: bash $0 VERSION API.jar libsvnjavahl-1.so LIBSVN_DIR [--https]" >&2
    exit 2
fi
if [[ $(uname -s) != Linux || $(uname -m) != x86_64 ]]; then
    echo 'This JavaHL smoke test requires Linux x86_64.' >&2
    exit 2
fi
version=$1
api=$(realpath -e -- "$2")
jni=$(realpath -e -- "$3")
libs=$(realpath -e -- "$4")
[[ -f "$api" && -f "$jni" && -d "$libs" ]] || { echo 'Invalid JavaHL or libsvn path.' >&2; exit 2; }
case "$api:$jni:$libs" in
    *[[:cntrl:]]*) echo 'Control characters are not supported in paths.' >&2; exit 2 ;;
esac
if [[ "$api$jni$libs" == *:* ]]; then
    echo 'Colons are not supported in Linux class/library paths.' >&2
    exit 2
fi
java=${JAVA_HOME:+$JAVA_HOME/bin/}java
script_dir=$(cd -- "$(dirname -- "$0")" && pwd)
sandbox=$(mktemp -d)
httpd_pid=
cleanup() {
    if [[ -n "$httpd_pid" ]]; then
        kill -TERM "$httpd_pid" 2>/dev/null || :
        wait "$httpd_pid" || :
    fi
    rm -rf -- "$sandbox"
}
trap cleanup EXIT
sandbox=$(realpath -e -- "$sandbox")
mkdir "$sandbox/empty"
transport=()
if [[ $https == true ]]; then
    umask 077
    source "$script_dir/loopback-https.sh"
    start_https_fixture "$sandbox"
    transport=("-Dsubclipse.smoke.httpsPort=$https_port")
fi
# A specific JNI file is mandatory; do not accept a working system JNI as fallback.
# Other system dependencies (libc, APR, etc.) may still be used.
env -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u _JAVA_OPTIONS -u LD_PRELOAD -u LD_AUDIT \
    HOME="$sandbox" LD_LIBRARY_PATH="$(dirname -- "$jni"):$libs" \
    "$java" "-Duser.home=$sandbox" "-Djava.io.tmpdir=$sandbox" \
    "-Djava.library.path=$sandbox/empty" "-Dsubversion.native.library=$jni" \
    "${transport[@]}" --class-path "$api" "$script_dir/JavaHLSmoke.java" "$version" "$api" "$jni" "$libs" "$sandbox"
if [[ $https == true ]]; then
    verify_https_fixture "$sandbox"
fi
