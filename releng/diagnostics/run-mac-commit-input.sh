#!/usr/bin/env bash
# SPDX-License-Identifier: EPL-1.0
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
task=$(mktemp -d "$RUNNER_TEMP/udi-mac-commit.XXXXXX")
echo "Evidence: $task"
cd "$task"
sdk=eclipse-platform-4.42-macosx-cocoa-aarch64.dmg
base=https://download.eclipse.org/eclipse/downloads/drops4/R-4.42-202611252300
curl -fLsS --retry 3 -o "$sdk" "$base/$sdk"
test "$(wc -c <"$sdk" | tr -d ' ')" = 87481407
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
curl -fLsS --retry 3 -o dev7.zip https://github.com/updateit-co-jp/udi-subclipse/releases/download/v5.0.0-dev7/subclipse-v5.0.0-dev7.zip
printf '%s  %s\n' 285ca57bf967ebe990d3632629d5f9f2f8ddfddef80649d303ad1e3bf1fe5bcf dev7.zip | shasum -a 256 -c -
mkdir home fixture classes
export HOME="$task/home"
cd Eclipse.app/Contents/Eclipse
driver=( "$JAVA_HOME/bin/java" -XstartOnFirstThread "-Duser.home=$HOME" -jar plugins/org.eclipse.equinox.launcher_*.jar -nosplash -consoleLog )
"${driver[@]}" -application org.eclipse.equinox.p2.director -repository "jar:file:$task/dev7.zip!/" -followReferences -installIU jp.updateit.subclipse.javahl.optional.feature.group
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
if [[ "$PATCH_FIRST_LAYOUT" == true ]]; then
# For this experiment only, install the candidate class into the isolated dev7 copy.
# The shipping archive remains untouched. The PR will do a normal Tycho build.
mkdir "$task/patch"
candidate="$root/bundles/subclipse.ui/src/jp/updateit/subclipse/ui/wizards/dialogs/SvnWizardCommitPage.java"
"$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$task/adapter-base.jar:plugins/*" -d "$task/patch" "$candidate"
appui=(plugins/jp.updateit.subclipse.ui_*.jar)
test "${#appui[@]}" = 1
"$JAVA_HOME/bin/jar" --update --file "${appui[0]}" -C "$task/patch" jp/updateit/subclipse/ui/wizards/dialogs
fi
"$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$task/adapter-base.jar:plugins/*" -d "$task/classes" "$root/releng/diagnostics/MacCommitInputProbe.java"
cat >"$task/manifest.mf" <<'MANIFEST'
Manifest-Version: 1.0
Bundle-ManifestVersion: 2
Bundle-SymbolicName: dots.commit.probe;singleton:=true
Bundle-Version: 1.0.0
Bundle-RequiredExecutionEnvironment: JavaSE-21
Require-Bundle: org.eclipse.core.runtime,org.eclipse.core.resources,
 org.eclipse.equinox.app,org.eclipse.swt,org.eclipse.jface,org.eclipse.ui,
 org.eclipse.team.core,jp.updateit.subclipse.core,jp.updateit.subclipse.ui,
 org.tigris.subversion.clientadapter
Import-Package: org.osgi.framework

MANIFEST
cat >"$task/plugin.xml" <<'PLUGIN'
<plugin><extension id="run" point="org.eclipse.core.runtime.applications"><application><run class="dots.commit.probe.MacCommitInputProbe"/></application></extension></plugin>
PLUGIN
"$JAVA_HOME/bin/jar" --create --file plugins/dots.commit.probe_1.0.0.jar --manifest "$task/manifest.mf" -C "$task/classes" . -C "$task" plugin.xml
printf '%s\n' 'dots.commit.probe,1.0.0,plugins/dots.commit.probe_1.0.0.jar,4,false' >> configuration/org.eclipse.equinox.simpleconfigurator/bundles.info
"${driver[@]}" -data "$task/workspace" -clean -application dots.commit.probe.run "$task/fixture"
