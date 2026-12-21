#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

# Cross-build the pre-release archive and record exactly what future native tests use.

set -euo pipefail
platform=$1
destination=$(realpath -m "$2")
cd "$(dirname "$0")/../.."
mkdir -p "$destination"
inputs=$(mktemp -d)
trap 'rm -rf -- "$inputs"' EXIT
case "$platform" in
    windows)
        # Pre-release mode still enforces original archive SHA, native provenance and notices.
        tag=$(python3 -B releng/javahl/prepare_windows_release.py --download-tag)
        gh release download "$tag" --repo updateit-co-jp/udi-javahl --pattern 'javahl-*-windows-x86_64.zip' --dir "$inputs"
        archives=("$inputs"/javahl-*-windows-x86_64.zip)
        [[ ${#archives[@]} == 1 && -f ${archives[0]} ]]
        python3 -B releng/javahl/prepare_windows_release.py "${archives[0]}" --mode prerelease
        python3 -B releng/javahl/test_prepare_windows_release.py
        python3 -B releng/javahl/test_stage_windows.py
        ;;
    macos)
        bash releng/javahl/fetch-javahl.sh macos-aarch64 macos-x86_64 --out "$inputs"
        python3 -B releng/javahl/prepare_macos_release.py "$inputs/macos-aarch64" "$inputs/macos-x86_64"
        python3 -B releng/javahl/test_prepare_macos_release.py
        python3 -B releng/javahl/test_stage_macos.py
        ;;
    *) echo "Unknown preview platform: $platform" >&2; exit 2 ;;
esac
python3 -B releng/javahl/test_preflight_native.py
python3 -B releng/javahl/test_verify_native_about.py
./mvnw -B -ntp -DforceContextQualifier="${BUILD_QUALIFIER:?release qualifier required}" -P"javahl-$platform" clean verify
python3 -B releng/verify-site.py
python3 -B "releng/javahl/verify_${platform}_site.py"
sites=(releng/javahl-"$platform"-site/target/*.zip)
test "${#sites[@]}" = 1
python3 -B releng/verify-svnkit-free.py "${sites[0]}"
python3 -B releng/verify-adapter-notices.py --javahl "${sites[0]}"
python3 -B releng/verify-release-version.py "${sites[0]}" "${PRODUCT_VERSION:?product version required}" "$platform"
unzip -tq "${sites[0]}"
cp -- "${sites[0]}" "$destination/candidate.zip"
git rev-parse HEAD > "$destination/source.sha"
(cd "$destination"; sha256sum candidate.zip > candidate.sha256)
