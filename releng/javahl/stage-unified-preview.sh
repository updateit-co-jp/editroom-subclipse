#!/usr/bin/env bash
# Stage the four pinned native fragments and one common API JAR for a unified p2 repository.

# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

set -euo pipefail
cd "$(dirname "$0")/../.."
inputs=$(mktemp -d)
trap 'rm -rf -- "$inputs"' EXIT
host=bundles/svnapi.javahl/lib

tag=$(python3 -B releng/javahl/prepare_windows_release.py --download-tag)
gh release download "$tag" --repo updateit-co-jp/udi-javahl --pattern 'javahl-*-windows-x86_64.zip' --dir "$inputs"
archives=("$inputs"/javahl-*-windows-x86_64.zip)
[[ ${#archives[@]} == 1 && -f ${archives[0]} ]]
python3 -B releng/javahl/prepare_windows_release.py "${archives[0]}" --mode prerelease
mv -- "$host" "$inputs/windows-host"

bash releng/javahl/fetch-javahl.sh linux-x86_64 macos-aarch64 macos-x86_64 --out "$inputs"
python3 -B releng/javahl/prepare_macos_release.py "$inputs/macos-aarch64" "$inputs/macos-x86_64"
mv -- "$host" "$inputs/macos-host"

# The Linux archive provides the one official JavaHL 1.15.0 API JAR in the host.
# This does not replace any of the separately verified Windows/macOS native files.
d="$inputs/linux-x86_64"
bash releng/javahl/stage-linux.sh --run-smoke "$d/lib/svn-javahl.jar" "$d/native" "$d/native/libsvnjavahl-1.so" \
  "$d/LICENSE" "$d/NOTICE" "$d/PROVENANCE.md"
python3 -B releng/javahl/record_unified_api.py "$inputs"
