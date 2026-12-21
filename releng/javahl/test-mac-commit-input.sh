#!/usr/bin/env bash
# SPDX-License-Identifier: EPL-1.0
set -euo pipefail
archive=$(realpath "$1")
test -s "$archive"
root=$(cd "$(dirname "$0")/../.." && pwd)
task=$(mktemp -d "$RUNNER_TEMP/udi-mac-commit.XXXXXX")
echo "Evidence: $task"
cd "$task"
sdk=eclipse-platform-4.42-macosx-cocoa-aarch64.dmg
base=https://download.eclipse.org/eclipse/downloads/drops4/R-4.42-202611252300
curl -fLsS --retry 3 -o "$sdk" "$base/$sdk"
printf '%s  %s\n' 7fabe74dd5fdb940e95949214459db48726d6f68c47716df9256e2ba3cbd6e5a "$sdk" | shasum -a 256 -c -
hdiutil verify "$sdk"
mkdir mount
hdiutil attach -readonly -nobrowse -noautoopen -mountpoint "$task/mount" "$sdk"
trap 'hdiutil detach "$task/mount" || true' EXIT
apps=(mount/*.app)
test "${#apps[@]}" = 1
ditto "${apps[0]}" Eclipse.app
hdiutil detach "$task/mount"
trap - EXIT
mkdir home fixture classes
export HOME="$task/home"
cd Eclipse.app/Contents/Eclipse
driver=( "$JAVA_HOME/bin/java" -XstartOnFirstThread "-Duser.home=$HOME" -jar plugins/org.eclipse.equinox.launcher_*.jar -nosplash -consoleLog )
"${driver[@]}" -application org.eclipse.equinox.p2.director -repository "jar:file:$archive!/" -followReferences -installIU jp.updateit.subclipse.javahl.optional.feature.group
python3 -B - "$task/adapter-base.jar" <<'PYTHON'
from pathlib import Path
from sys import argv
from zipfile import ZipFile
import re
bundle,=Path("plugins").glob("org.tigris.subversion.clientadapter_*.jar")
with ZipFile(bundle) as z:
    entry,=(n for n in z.namelist() if re.fullmatch(r"lib/adapter-base(?:-[^/]+)?[.]jar",n))
    Path(argv[1]).write_bytes(z.read(entry))
PYTHON
"$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$task/adapter-base.jar:plugins/*" -d "$task/classes" "$root/releng/javahl/MacCommitInputSmoke.java"
cat >"$task/manifest.mf" <<'MANIFEST'
Manifest-Version: 1.0
Bundle-ManifestVersion: 2
Bundle-SymbolicName: dots.commit.input;singleton:=true
Bundle-Version: 1.0.0
Bundle-RequiredExecutionEnvironment: JavaSE-21
Require-Bundle: org.eclipse.core.runtime,org.eclipse.core.resources,
 org.eclipse.equinox.app,org.eclipse.swt,org.eclipse.jface,org.eclipse.ui,
 org.eclipse.team.core,jp.updateit.subclipse.core,jp.updateit.subclipse.ui,
 org.tigris.subversion.clientadapter
Import-Package: org.osgi.framework

MANIFEST
cat >"$task/plugin.xml" <<'PLUGIN'
<plugin><extension id="run" point="org.eclipse.core.runtime.applications"><application><run class="dots.commit.input.MacCommitInputSmoke"/></application></extension></plugin>
PLUGIN
"$JAVA_HOME/bin/jar" --create --file plugins/dots.commit.input_1.0.0.jar --manifest "$task/manifest.mf" -C "$task/classes" . -C "$task" plugin.xml
printf '%s\n' 'dots.commit.input,1.0.0,plugins/dots.commit.input_1.0.0.jar,4,false' >> configuration/org.eclipse.equinox.simpleconfigurator/bundles.info
"${driver[@]}" -data "$task/workspace" -clean -application dots.commit.input.run "$task/fixture"
