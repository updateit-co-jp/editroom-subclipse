#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
# SPDX-License-Identifier: EPL-1.0
"""Run standalone Java regression tests against a disposable, installed p2 candidate."""
import argparse
import os
import re
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
TESTS = ROOT / "releng/tests"
# These are Eclipse entry points, not Java applications. See docs/java-tests.md.
WORKBENCH = {
    "ConfigureTagsRevisionTest.java", "CoreStartupTest.java", "HistoryChangePathSelectionTest.java",
    "MylynRepositoryMatchTest.java", "MylynTaskReferenceTest.java", "SvnPropertiesWindowTest.java",
}


def one(items, label):
    values = list(items)
    if len(values) != 1:
        raise ValueError(f"expected one {label}, found {len(values)}")
    return values[0]


def run(plugins, temp):
    graph = one(plugins.glob("jp.updateit.subclipse.graph_*.jar"), "installed graph bundle")
    adapter = one(plugins.glob("org.tigris.subversion.clientadapter_*.jar"), "installed SVN adapter")
    api = temp / "adapter-base.jar"
    with ZipFile(adapter) as jar:
        name = one((n for n in jar.namelist() if re.fullmatch(r"lib/adapter-base(?:-[^/]+)?\.jar", n)),
                   "nested SVN adapter API")
        api.write_bytes(jar.read(name))
    classes = temp / "classes"
    classes.mkdir()
    # RevisionGraphMessagesTest reads unqualified plugin.properties. Flat classpaths
    # do not have OSGi bundle scoping, so give the graph resource explicit priority.
    deps = sorted(p for p in plugins.glob("*.jar") if p != graph and ".source_" not in p.name)
    cp = os.pathsep.join(map(str, [classes, graph, api, *deps]))
    candidates = sorted(TESTS.rglob("*.java"))
    missing = WORKBENCH - {p.relative_to(TESTS).as_posix() for p in candidates}
    if missing:
        raise ValueError("obsolete Workbench exclusions: " + ", ".join(sorted(missing)))
    tests = [p for p in candidates if p.relative_to(TESTS).as_posix() not in WORKBENCH]
    if not tests:
        raise ValueError("no standalone Java regression tests found")
    # The JDK's compiler module and the runner use the same Java installation.
    java = ["java", "-Xmx384m", "-XX:ActiveProcessorCount=2", f"-Djava.io.tmpdir={temp}",
            f"-Duser.home={temp}", "-Duser.language=en", "-Duser.country=US"]
    subprocess.run([*java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "21", "-target", "21",
                    "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", str(classes),
                    *map(str, tests)], cwd=ROOT, timeout=180, check=True)
    failed = []
    for source in tests:
        match = re.search(r"^\s*package\s+([\w.]+)\s*;", source.read_text(encoding="utf-8"), re.M)
        main = (match[1] + "." if match else "") + source.stem
        try:
            subprocess.run([*java, "-ea", "-cp", cp, main], cwd=ROOT, timeout=60, check=True)
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            failed.append(main)
        print(f"{'FAIL' if main in failed else 'PASS'} {main}", flush=True)
    print(f"{len(tests) - len(failed)}/{len(tests)} passed; {len(WORKBENCH)} Workbench entries excluded")
    if failed:
        raise SystemExit("Failed: " + ", ".join(failed))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("plugins", type=Path, help="plugins directory of the Linux p2 candidate installation")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="subclipse-java-tests-") as scratch:
        run(args.plugins.resolve(strict=True), Path(scratch))
