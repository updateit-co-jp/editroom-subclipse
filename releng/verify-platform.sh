#!/usr/bin/env bash
# Install the actual site ZIP on fresh Linux x86_64 platforms with the same JDK.
set -euo pipefail
if [[ -n "${ECLIPSE_ARCHIVES:-}" ]]; then ECLIPSE_ARCHIVES=$(realpath "$ECLIPSE_ARCHIVES"); fi
cd "$(dirname "$0")/.."
site=$(python3 -c 'from pathlib import Path; site, = Path("releng/update-site/target").glob("*.zip"); print("jar:" + site.resolve().as_uri() + "!/")')
feature=org.tigris.subversion.subclipse.feature.group
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT

platform() {
    local version=$1 build=$2 digest=$3
    local file=eclipse-platform-$version-linux-gtk-x86_64.tar.gz
    local url=https://archive.eclipse.org/eclipse/downloads/drops4/R-$version-$build/$file
    if [[ -n "${ECLIPSE_ARCHIVES:-}" ]]; then
        cp "$ECLIPSE_ARCHIVES/$file" "$scratch/$file"
    else
        curl -fsSL --retry 3 "$url" -o "$scratch/$file"
    fi
    echo "$digest  $scratch/$file" | sha512sum -c -
    mkdir "$scratch/$version"
    tar -xzf "$scratch/$file" -C "$scratch/$version"
    cd "$scratch/$version/eclipse"
}

director() {
    java -Duser.home="$scratch" -jar plugins/org.eclipse.equinox.launcher_*.jar \
        -nosplash -nl en -application org.eclipse.equinox.p2.director "$@"
}

# No external repository: p2 must not upgrade the IDE during this test.
platform 4.35 202502280140 ccdb89048e668a1c36d422ddf1978d3f06f496ad78366733f370a1f4b7d7efcac8283f0299e21690bce780baa29ebbed786d6de2871609d9ffda2ac78a3f80c5
if director -repository "$site" -installIU "$feature" >"$scratch/old.log" 2>&1; then
    echo 'Unexpected install on 4.35' >&2
    exit 1
fi
cat "$scratch/old.log"
grep -E 'org\.eclipse\.platform\.feature\.group.*4\.36\.0' "$scratch/old.log"

platform 4.36 202505281830 cbd9055e959bd951d0cc52d9511db7ce6409618e4cba06a7f8f8f043510f3fd6ce2ddc846e8db5a52f79c941b41db6e78ed249bb4355999f22999f2ac9d6a67d
director -repository "$site" -installIU "$feature"
director -listInstalledRoots | grep -F "$feature/"
