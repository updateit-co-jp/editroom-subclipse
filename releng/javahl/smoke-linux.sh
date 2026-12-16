#!/usr/bin/env bash
# Preflight for already-built JavaHL files. Does not download or install anything.
set -euo pipefail

if [[ $# != 4 || ! "$1" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Usage: bash $0 VERSION API.jar libsvnjavahl-1.so LIBSVN_DIR" >&2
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
trap 'rm -rf -- "$sandbox"' EXIT
mkdir "$sandbox/empty"
# A specific JNI file is mandatory; do not accept a working system JNI as fallback.
# Other system dependencies (libc, APR, etc.) may still be used.
env -u JAVA_TOOL_OPTIONS -u JDK_JAVA_OPTIONS -u _JAVA_OPTIONS -u LD_PRELOAD -u LD_AUDIT \
    HOME="$sandbox" LD_LIBRARY_PATH="$(dirname -- "$jni"):$libs" \
    "$java" "-Duser.home=$sandbox" "-Djava.io.tmpdir=$sandbox" \
    "-Djava.library.path=$sandbox/empty" "-Dsubversion.native.library=$jni" \
    --class-path "$api" "$script_dir/JavaHLSmoke.java" "$version" "$api" "$jni" "$libs" "$sandbox"
