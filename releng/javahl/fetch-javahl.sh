#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

# Download the pinned udi-javahl release assets, verify their SHA-256, and unpack them.
# Requires gh, sha256sum or shasum, and unzip.
#
#   fetch-javahl.sh PLATFORM... [--out DIR]   verify against pins; unpack to DIR/<platform>/
#   fetch-javahl.sh --print-hashes            print the hashes of the pinned release to pin

set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
props=$here/javahl-release.properties
prop() { sed -n "s/^$1=//p" "$props" | head -1; }
repo=$(prop repo); tag=$(prop tag); version=${tag#v}
[[ -n "$repo" && "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "bad $props" >&2; exit 2; }
sha() { if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

out=$here/staged; print=false; platforms=()
while (( $# )); do
    case $1 in
        --print-hashes) print=true ;;
        --out) out=$2; shift ;;
        *) platforms+=("$1") ;;
    esac
    shift
done
all=(linux-x86_64 linux-aarch64 macos-aarch64 macos-x86_64 windows-x86_64)
$print && platforms=("${all[@]}")
(( ${#platforms[@]} )) || { echo "no platform given" >&2; exit 2; }

tmp=$(mktemp -d); trap 'rm -rf -- "$tmp"' EXIT
for p in "${platforms[@]}"; do
    [[ " ${all[*]} " == *" $p "* ]] || { echo "unknown platform $p" >&2; exit 2; }
    asset=javahl-$version-$p.zip
    gh release download "$tag" --repo "$repo" --pattern "$asset" --dir "$tmp"
    actual=$(sha "$tmp/$asset")
    if $print; then echo "sha256.$p=$actual"; continue; fi
    pinned=$(prop "sha256.$p")
    [[ -n "$pinned" ]] || { echo "::error::sha256.$p is not pinned in javahl-release.properties" >&2; exit 1; }
    [[ "$pinned" == "$actual" ]] || { echo "::error::$asset hash $actual does not match the pinned $pinned" >&2; exit 1; }
    rm -rf -- "${out:?}/$p"; mkdir -p "$out/$p"
    unzip -q "$tmp/$asset" -d "$out/$p"
    [[ -s "$out/$p/lib/svn-javahl.jar" && -d "$out/$p/native" && -s "$out/$p/NOTICE" ]] \
        || { echo "::error::$asset does not have the expected layout" >&2; exit 1; }
    echo "verified $asset ($actual)"
done
