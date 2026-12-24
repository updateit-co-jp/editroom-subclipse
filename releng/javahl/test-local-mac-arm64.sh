#!/usr/bin/env bash
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html
# Run the two macOS arm64 release checks without registering a self-hosted runner.
set -euo pipefail
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
usage() { echo 'Usage: bash releng/javahl/test-local-mac-arm64.sh BUILD_RUN_ID'; }
if [[ ${1:-} == --help ]]; then usage; exit; fi
[[ $# == 1 && $1 =~ ^[1-9][0-9]*$ ]] || { usage >&2; exit 2; }
run=$1
repo=updateit-co-jp/editroom-subclipse
[[ $(uname -s) == Darwin && $(uname -m) == arm64 ]] || die 'Use native Apple Silicon macOS (not Rosetta).'
os=$(sw_vers -productVersion); [[ ${os%%.*} -ge 15 ]] || die 'macOS Sequoia 15 or newer required.'
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
python=$(command -v python3.13) || die 'Python 3.13 required (python3.13).'
jdk21=${JAVA21_HOME:-$(/usr/libexec/java_home -F -v 21 -a arm64)}
jdk25=${JAVA25_HOME:-$(/usr/libexec/java_home -F -v 25 -a arm64)}
for major in 21 25; do
  home=$jdk21; [[ $major == 21 ]] || home=$jdk25
  details=$("$home/bin/java" -XshowSettings:properties -version 2>&1)
  grep -Eq "^[[:space:]]*java.specification.version = $major[[:space:]]*$" <<<"$details" &&
    grep -Eq '^[[:space:]]*os.arch = aarch64[[:space:]]*$' <<<"$details" ||
    die "Set JAVA${major}_HOME to the native Temurin JDK $major."
done

meta=$(gh api "repos/$repo/actions/runs/$run" --jq '[.event,.path,.head_branch,.head_sha,.head_repository.full_name] | @tsv')
IFS=$'\t' read -r event path tag sha origin <<<"$meta"
[[ $event == push && $path == .github/workflows/build.yml && $origin == "$repo" &&
   $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+[.-](release|dev[0-9]+|rc[0-9]+)$ &&
   $sha =~ ^[0-9a-f]{40}$ ]] || die 'Use the Build run of an official release tag push, not a PR or branch run.'
local_sha=$(git -C "$root" rev-parse --verify "refs/tags/$tag^{commit}") ||
  die "Fetch the official $tag tag first."
[[ $local_sha == "$sha" ]] || die "Local tag $tag does not match run $run; check for a replaced tag."

work=$(mktemp -d "${TMPDIR:-/tmp}/subclipse-arm64.XXXXXX")
work=$(cd "$work" && pwd -P)
echo "Work/evidence: $work"
cleanup() {
  result=$?
  local mounts
  if ! mounts=$(mount) || grep -F " on $work/" <<<"$mounts" >/dev/null; then
    echo "A test image is still mounted under $work; detach it before removing this directory." >&2
    return
  fi
  if [[ $result == 0 ]]; then
    rm -rf -- "$work/payload"
  else
    echo "No local PASS. Evidence retained in $work; remove it after inspection." >&2
  fi
}
trap cleanup EXIT
mkdir -p "$work/payload/src" "$work/payload/bin"
cd "$work/payload"
gh run download "$run" --repo "$repo" -n unified-javaHL-preview -D artifact
[[ $(cat artifact/source.sha) == "$sha" ]] || die 'Candidate source SHA does not match this tag/run.'
expected=$(awk 'NF == 2 && $2 == "candidate.zip" {print $1}' artifact/candidate.sha256)
[[ $expected =~ ^[0-9a-f]{64}$ ]] || die 'Missing candidate.zip SHA-256.'
(cd artifact && printf '%s  candidate.zip\n' "$expected" | shasum -a 256 -c -)
site="$PWD/artifact/candidate.zip"
git -C "$root" archive "$sha" releng/javahl | tar -xf - -C src
scripts="$PWD/src/releng/javahl"
ln -s "$python" bin/python3
export PATH="$PWD/bin:$PATH" RUNNER_TEMP="$PWD"
export PYTHONDONTWRITEBYTECODE=1
unset GH_TOKEN GITHUB_TOKEN CLASSPATH _JAVA_OPTIONS JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS
printf 'run=%s tag=%s source=%s candidate_sha256=%s macOS=%s\n' "$run" "$tag" "$sha" "$expected" "$os" | tee "$work/result.txt"
(
  set -e
  sdk=eclipse-platform-4.36-macosx-cocoa-aarch64.dmg
  curl -fLsS --retry 3 -o "$sdk" "https://archive.eclipse.org/eclipse/downloads/drops4/R-4.36-202505281830/$sdk"
  printf '%s  %s\n' eac052591813838c7c4ef03a25805a0f9fa0526e8b291173b638d745aec15c3f33d59cf98bf7c7104d77d11a3811d22d5cb609a0862250183564e134fdc4da34 "$sdk" | shasum -a 512 -c -
  mkdir cocoa-mount
  hdiutil attach -readonly -nobrowse -noautoopen -mountpoint "$PWD/cocoa-mount" "$sdk"
  trap 'hdiutil detach "$PWD/cocoa-mount"' EXIT
  apps=(cocoa-mount/*.app)
  [[ ${#apps[@]} == 1 && -d "${apps[0]}" ]] || die 'Expected one Eclipse.app.'
  JAVA_HOME="$jdk21" "$python" -B "$scripts/test_macos_eclipse.py" --arch aarch64 --eclipse "${apps[0]}" --site "$site" --work "$PWD/fresh-p2" --unified-site
) 2>&1 | tee "$work/javahl.log"
JAVA_HOME="$jdk25" bash "$scripts/test-mac-commit-input.sh" "$site" 2>&1 | tee "$work/commit-input.log"
echo 'PASS LOCAL macOS arm64: p2/JavaHL and Team Commit input' | tee -a "$work/result.txt"
