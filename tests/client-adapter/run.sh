#!/bin/sh
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

# Run from the repository root after mvn package, using the same JDK and Tycho cache.

set -eu
cache=${M2_REPO:-"$HOME/.m2/repository"}/p2/osgi/bundle
cp=bundles/svnapi.core/target/classes
test -f "$cp/org/tigris/subversion/clientadapter/Activator.class" || {
  echo 'Run mvn package first.' >&2
  exit 1
}
cp="$cp:bundles/subclipse.ui/target/classes:bundles/subclipse.core/target/classes"
cp="$cp:bundles/subclipse.ui/src:bundles/subclipse.core/src"
for jar in bundles/svnapi.core/lib/adapter-base-*.jar \
           "$cache"/org.eclipse.core.*/*/*.jar "$cache"/org.eclipse.equinox.*/*/*.jar \
           "$cache"/org.osgi.service.prefs/*/*.jar "$cache"/org.eclipse.osgi/*/*.jar "$cache"/org.eclipse.jface/*/*.jar \
           "$cache"/org.eclipse.team.core/*/*.jar "$cache"/org.eclipse.swt*/*/*.jar; do
  case "$jar" in */*.source/*) continue ;; esac
  cp="$cp:$jar"
done
out=target/client-adapter-test
mkdir -p "$out"
javac -encoding UTF-8 -cp "$cp" -d "$out" tests/client-adapter/*.java
java -cp "$out:$cp" org.tigris.subversion.clientadapter.JavaHLRegistrationTest
java -cp "$out:$cp" jp.updateit.subclipse.ui.authentication.KeyFileHistoryTest
for language in en ja; do
  java -Duser.language="$language" -cp "$out:$cp" jp.updateit.subclipse.ui.ClientSelectionTest
done
java -cp "$out:$cp" jp.updateit.subclipse.ui.conflicts.ConflictPathTest
python3 tests/client-adapter/verify-p2-core.py releng/update-site/target/*.zip
if [ "${WITH_JAVAHL:-false}" = true ]; then
  python3 tests/client-adapter/verify-p2-core.py --javahl releng/javahl-site/target/*.zip
fi
