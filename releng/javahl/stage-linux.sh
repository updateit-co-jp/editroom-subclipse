#!/usr/bin/env bash
# Stage binaries for the optional Linux x86_64 update site.
set -euo pipefail
if [[ $# != 6 || $(uname -s) != Linux || $(uname -m) != x86_64 ]]; then
    echo "Usage (Linux x86_64): bash $0 API.jar LIBSVN_DIR JNI.so LICENSE NOTICE PROVENANCE.md" >&2
    exit 2
fi
api=$(realpath -e -- "$1")
libs=$(realpath -e -- "$2")
jni=$(realpath -e -- "$3")
license=$(realpath -e -- "$4")
notice=$(realpath -e -- "$5")
provenance=$(realpath -e -- "$6")
cd "$(dirname -- "$0")/../.."
host=bundles/svnapi.javahl/lib
fragment=bundles/svnapi.javahl.linux.x86_64/native
for input in "$api" "$jni" "$license" "$notice" "$provenance"; do
    [[ -f "$input" && -s "$input" ]] || { echo "Missing input: $input" >&2; exit 2; }
done
[[ ! -e "$host" && ! -e "$fragment" ]] || {
    echo "Staging is already present. Use a clean checkout/worktree for new inputs." >&2
    exit 2
}

# Prepare everything before changing the worktree. No host dependencies are copied.
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
mkdir "$scratch/native" "$scratch/lib"
cp -- "$api" "$scratch/lib/svn-javahl.jar"
# Reuse the adapter already distributed by this repository; do not take this from the JNI packages.
cp -- bundles/svnapi.javahl/vendor/adapter-javahl-1.9.4.jar "$scratch/lib/adapter-javahl.jar"
cp -- "$jni" "$scratch/native/libsvnjavahl-1.so"
shopt -s nullglob
svn_libraries=("$libs"/libsvn_*-1.so.[0-9])
(( ${#svn_libraries[@]} )) || { echo "No libsvn shared libraries in $libs" >&2; exit 2; }
for path in "${svn_libraries[@]}"; do
    cp -- "$path" "$scratch/native/$(basename -- "$path")"
done
for path in "$scratch/native/"*.so*; do
    # Use $ORIGIN before the process's search path, including for indirect libsvn dependencies.
    # The runtime wrapper still verifies every actual SVN library mapping.
    patchelf --force-rpath --set-rpath '$ORIGIN' "$path"
done
cp -- "$license" "$scratch/native/LICENSE"
cp -- "$notice" "$scratch/native/NOTICE"
cp -- "$provenance" "$scratch/native/PROVENANCE.md"
# Record the actual bytes going into the fragment and host after applying the packaging change.
(cd "$scratch"; sha256sum lib/*.jar native/*.so*) > "$scratch/native/SHA256SUMS"
mv -- "$scratch/native" "$fragment"
mv -- "$scratch/lib" "$host"
