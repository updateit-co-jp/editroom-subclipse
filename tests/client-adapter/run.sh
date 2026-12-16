#!/bin/sh
# Run from the repository root after mvn package, using the same JDK and Tycho cache.
set -eu
cache=${M2_REPO:-"$HOME/.m2/repository"}/p2/osgi/bundle
cp=bundles/svnapi.core/target/classes
test -f "$cp/org/tigris/subversion/clientadapter/Activator.class" || {
  echo 'Run mvn package first.' >&2
  exit 1
}
cp="$cp:bundles/subclipse.ui/target/classes:bundles/subclipse.core/target/classes"
for jar in "$cache"/org.eclipse.jface/*/*.jar bundles/svnapi.core/lib/adapter-base-*.jar \
           "$cache"/org.eclipse.core.runtime/*/*.jar "$cache"/org.eclipse.osgi/*/*.jar \
           "$cache"/org.eclipse.equinox.common/*/*.jar "$cache"/org.eclipse.equinox.registry/*/*.jar; do
  cp="$cp:$jar"
done
out=target/client-adapter-test
mkdir -p "$out"
javac -encoding UTF-8 -cp "$cp" -d "$out" tests/client-adapter/ClientSelectionTest.java
java -cp "$out:$cp" org.tigris.subversion.subclipse.ui.ClientSelectionTest
