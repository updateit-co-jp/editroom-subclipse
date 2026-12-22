#!/usr/bin/env bash
# SPDX-License-Identifier: EPL-1.0
set -euo pipefail
sdk=$(realpath "$1")
site=$(realpath "$2")
python3 -B - "$site" <<'PY'
from io import BytesIO
from sys import argv
from xml.etree import ElementTree
from zipfile import ZipFile

with ZipFile(argv[1]) as site:
    assert not any(n.startswith("plugins/org.eclipse.jdt.") for n in site.namelist())
    with ZipFile(BytesIO(site.read("content.jar"))) as content:
        root = ElementTree.fromstring(content.read("content.xml"))
ui, = [unit for unit in root.findall("./units/unit") if unit.get("id") == "jp.updateit.subclipse.ui"]
jdt, = [
    requirement for requirement in ui.findall("./requires/required")
    if requirement.get("namespace") == "java.package" and requirement.get("name") == "org.eclipse.jdt.core"
]
assert jdt.get("optional") == "true" and jdt.get("greedy") == "false", jdt.attrib
PY
src=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d "${RUNNER_TEMP:-/tmp}/jdt-commit-warning.XXXXXXXX")
cd "$work"
mkdir home workspace classes
export HOME="$work/home"
printf '%s  %s\n' cbd9055e959bd951d0cc52d9511db7ce6409618e4cba06a7f8f8f043510f3fd6ce2ddc846e8db5a52f79c941b41db6e78ed249bb4355999f22999f2ac9d6a67d "$sdk" | sha512sum -c -
tar -xf "$sdk"
cd eclipse
app=("$JAVA_HOME/bin/java" "-Duser.home=$HOME" -jar plugins/org.eclipse.equinox.launcher_*.jar -nosplash -consoleLog)
p2="${P2_JDT_REPO:-https://download.eclipse.org/releases/2025-06/202506111000/}"
"${app[@]}" -application org.eclipse.equinox.p2.director -repository "$p2" -installIU org.eclipse.jdt.feature.group
"${app[@]}" -application org.eclipse.equinox.p2.director -repository "jar:file:$site!/" -followReferences -installIU jp.updateit.subclipse.javahl.optional.feature.group
python3 -B - "$work/api.jar" <<'PY'
from io import BytesIO
from pathlib import Path
from sys import argv
from zipfile import ZipFile
adapter, = Path("plugins").glob("org.tigris.subversion.clientadapter_*.jar")
with ZipFile(adapter) as archive:
    name, = [n for n in archive.namelist() if n.startswith("lib/adapter-base") and n.endswith(".jar")]
    Path(argv[1]).write_bytes(archive.read(name))
PY
"$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$work/api.jar:plugins/*" -d "$work/classes" "$src/JdtCommitWarningSmoke.java" "$src/JdtPackageRenameSmoke.java"
cat >"$work/manifest.mf" <<'MANIFEST'
Manifest-Version: 1.0
Bundle-ManifestVersion: 2
Bundle-SymbolicName: dots.jdt.commit;singleton:=true
Bundle-Version: 1.0.0
Bundle-RequiredExecutionEnvironment: JavaSE-21
Require-Bundle: org.eclipse.core.runtime,org.eclipse.core.resources,
 org.eclipse.equinox.app,org.eclipse.swt,org.eclipse.jface,org.eclipse.ui,
 org.eclipse.team.core,org.eclipse.jdt.core,jp.updateit.subclipse.core,
 jp.updateit.subclipse.ui,org.tigris.subversion.clientadapter,
 org.eclipse.ltk.core.refactoring,org.eclipse.jdt.core.manipulation,
 org.eclipse.jdt.ui

MANIFEST
cat >"$work/plugin.xml" <<'PLUGIN'
<plugin><extension id="run" point="org.eclipse.core.runtime.applications"><application><run class="dots.jdt.commit.JdtCommitWarningSmoke"/></application></extension><extension id="rename" point="org.eclipse.core.runtime.applications"><application><run class="dots.jdt.commit.JdtPackageRenameSmoke"/></application></extension></plugin>
PLUGIN
"$JAVA_HOME/bin/jar" --create --file plugins/dots.jdt.commit_1.0.0.jar --manifest "$work/manifest.mf" -C "$work/classes" . -C "$work" plugin.xml
printf '%s\n' 'dots.jdt.commit,1.0.0,plugins/dots.jdt.commit_1.0.0.jar,4,false' >> configuration/org.eclipse.equinox.simpleconfigurator/bundles.info
cd "$work"
mkdir -p seed/nested/{src,tests,build-bytecode,test-bytecode} seed/bin
printf 'class Example {}\n' >seed/nested/src/Example.java
printf 'class TestExample {}\n' >seed/nested/tests/TestExample.java
printf 'tracked\n' >seed/nested/build-bytecode/Tracked.class
printf 'remove while keeping local\n' >seed/nested/build-bytecode/Removed.class
printf 'outside JDT output\n' >seed/bin/Ordinary.class
svnadmin create repo
url="file://$work/repo"
svn import -q seed "$url" -m synthetic-fixture
svn checkout -q "$url" workspace/FixtureParent
wc=workspace/FixtureParent
printf 'changed\n' >>"$wc/nested/build-bytecode/Tracked.class"
printf 'outside output changed\n' >>"$wc/bin/Ordinary.class"
printf 'new test output\n' >"$wc/nested/test-bytecode/New.class"
svn add -q "$wc/nested/test-bytecode/New.class"
svn delete -q --keep-local "$wc/nested/build-bytecode/Removed.class"
cd eclipse
timeout 100 "${app[@]}" -clean -data "$work/workspace" -application dots.jdt.commit.run |
  tee "$work/eclipse.log"
grep -F 'PASS JDT nested default/per-source output warning' "$work/eclipse.log"
grep -F 'PASS no JDT warning for cleanup delete and unrelated same-name bin' "$work/eclipse.log"
for _ in $(seq 1 15); do
  [[ "$(svnlook youngest "$work/repo")" == 2 ]] && break
  sleep 1
done
[[ "$(svnlook youngest "$work/repo")" == 2 ]]
svnlook changed -r2 "$work/repo" | tee "$work/published-paths.log"
grep -Fx 'U   bin/Ordinary.class' "$work/published-paths.log"
grep -Fx 'D   nested/build-bytecode/Removed.class' "$work/published-paths.log"
test "$(wc -l <"$work/published-paths.log")" = 2

# Renaming a package with its subpackages must keep the history of the parent folder too.
cd "$work"
mkdir -p rename-seed/bin rename-seed/src/demo/before/sub/deep
printf 'package demo.before;\npublic class Parent {}\n' >rename-seed/src/demo/before/Parent.java
printf 'package demo.before.sub;\npublic class Child extends demo.before.Parent {}\n' >rename-seed/src/demo/before/sub/Child.java
printf 'package demo.before.sub.deep;\npublic class Deep extends demo.before.sub.Child {}\n' >rename-seed/src/demo/before/sub/deep/Deep.java
printf 'text\n' >rename-seed/src/demo/before/notes.txt
svnadmin create rename-repo
svn import -q rename-seed "file://$work/rename-repo" -m synthetic-fixture
svn checkout -q "file://$work/rename-repo" rename-workspace/RenameFixture
cd eclipse
timeout 200 "${app[@]}" -clean -data "$work/rename-workspace" -application dots.jdt.commit.rename |
  tee "$work/rename.log"
grep -F 'PASS JDT package rename keeps parent and child history' "$work/rename.log"
grep -F 'PASS JDT package rename is taken back after cancellation and failure' "$work/rename.log"
grep -F 'PASS JDT package rename undo' "$work/rename.log"
grep -F 'PASS JDT partial package rename leaves the parent alone' "$work/rename.log"
