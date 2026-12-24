#!/usr/bin/env python3
# Copyright (c) 2026 udi-subclipse contributors.
# SPDX-License-Identifier: EPL-1.0

"""Exercise fresh Linux p2 installations in isolated Eclipse workspaces."""

import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import tarfile
import platform
from zipfile import ZipFile


CORE_IU = "jp.updateit.subclipse.feature.group"
CORE_BUNDLE = "jp.updateit.subclipse.core"
UI_BUNDLE = "jp.updateit.subclipse.ui"
PROBE = "jp.updateit.subclipse.p2smoke"
HERE = Path(__file__).resolve().parent


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def p2_location(path):
    path = path.resolve(strict=True)
    if path.is_dir():
        return path.as_uri() + "/"
    return "jar:" + path.as_uri() + "!/"


def single(items, description):
    items = list(items)
    require(len(items) == 1, f"expected one {description}: {items}")
    return items[0]


class Runner:
    def __init__(self, args):
        self.args = args
        self.root = args.work.resolve()
        self.root.mkdir(parents=True, exist_ok=False)
        self.logs = self.root / "logs"
        self.logs.mkdir()
        self.home = self.root / "home"
        self.home.mkdir()
        self.tmp = self.root / "tmp"
        self.tmp.mkdir()
        self.fixture = self.root / "fixture"
        self.fixture.mkdir()
        self.jdk_bin = Path(os.environ["JAVA_HOME"]).resolve() / "bin"
        self.env = dict(os.environ)
        for name in ("CLASSPATH", "_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"):
            self.env.pop(name, None)
        for name in ("LD_PRELOAD", "LD_LIBRARY_PATH"):
            self.env.pop(name, None)
        self.env["TEMP"] = str(self.tmp)
        self.env["TMP"] = str(self.tmp)
        self.env["HOME"] = str(self.home)
        self.empty_native_search = self.root / "empty-native-search"
        self.empty_native_search.mkdir()

    def run(self, label, command, cwd=None, timeout=240):
        print(f"== {label}", flush=True)
        log = self.logs / (label + ".log")
        with log.open("wb") as out:
            result = subprocess.run(command, cwd=cwd, env=self.env, stdout=out,
                                    stderr=subprocess.STDOUT, timeout=timeout, check=False)
        raw = log.read_bytes().decode("utf-8", errors="replace")
        print(raw, end="", flush=True)
        require(result.returncode == 0, f"{label} failed ({result.returncode}); see {log}")
        return raw

    def java_args(self, eclipse, native_search=None):
        jar = single((eclipse / "plugins").glob("org.eclipse.equinox.launcher_*.jar"), "launcher")
        native_search = native_search or self.empty_native_search
        return [str(self.jdk_bin / "java"), f"-Duser.home={self.home}",
                f"-Djava.io.tmpdir={self.tmp}", f"-Djava.library.path={native_search}",
                "-Dfile.encoding=UTF-8", "-jar", str(jar), "-nosplash", "-consoleLog", "-nl", "en"]

    def director(self, label, eclipse, *ops):
        return self.run(label, self.java_args(eclipse)
                        + ["-application", "org.eclipse.equinox.p2.director", *ops], cwd=eclipse)

    def installed_root(self, label, eclipse, feature):
        output = self.director(label, eclipse, "-listInstalledRoots")
        expression = r"^" + re.escape(feature) + r"/([^\s]+)\s*$"
        matches = re.findall(expression, output, flags=re.M)
        return single(matches, f"installed {feature} version")

    @staticmethod
    def bundle_cfg(eclipse):
        return eclipse / "configuration/org.eclipse.equinox.simpleconfigurator/bundles.info"

    def bundle(self, eclipse, name):
        cfg = self.bundle_cfg(eclipse)
        for line in cfg.read_text(encoding="utf-8").splitlines():
            parts = line.split(",")
            if parts[0] == name:
                require(len(parts) == 5 and ":" not in parts[2], f"unexpected p2 bundle path: {line}")
                src = (eclipse / parts[2]).resolve(strict=True)
                require(src.is_relative_to(eclipse), f"p2 bundle outside installation: {src}")
                return parts[1], src
        raise RuntimeError(f"missing bundle {name} in {cfg}")

    def build_probe(self, eclipse):
        _, adapter = self.bundle(eclipse, "org.tigris.subversion.clientadapter")
        output = self.root / "probe"
        output.mkdir()
        manifest = output / "manifest.mf"
        manifest.write_text(
            "Manifest-Version: 1.0\nBundle-ManifestVersion: 2\n"
            f"Bundle-SymbolicName: {PROBE};singleton:=true\nBundle-Version: 1.0.0\n"
            "Bundle-RequiredExecutionEnvironment: JavaSE-21\n"
            "Require-Bundle: org.eclipse.core.runtime,org.eclipse.equinox.app,\n"
            " org.eclipse.equinox.preferences,org.tigris.subversion.clientadapter,\n"
            f" {CORE_BUNDLE},{UI_BUNDLE},\n"
            " org.eclipse.core.resources,org.eclipse.team.core,org.eclipse.team.ui,org.eclipse.compare,\n"
            " org.eclipse.swt,org.eclipse.jface,org.eclipse.ui\n"
            "Import-Package: org.eclipse.core.resources,org.eclipse.team.core,\n"
            " org.osgi.framework,org.osgi.service.prefs\n\n", encoding="ascii")
        plugin = output / "plugin.xml"
        plugin.write_text(
            '<?xml version="1.0" encoding="UTF-8"?>\n<plugin>'
            '<extension id="run" point="org.eclipse.core.runtime.applications"><application>'
            f'<run class="{PROBE}.EclipseLinuxSmoke"/></application></extension>'
            '<extension id="svnkit-fixture" point="org.tigris.subversion.clientadapter.wrapper">'
            f'<svnclient class="{PROBE}.EclipseLinuxSmoke$FixtureSvnKit" '
            'id="svnkit" name="Independent test adapter"/></extension></plugin>\n',
            encoding="utf-8")
        with ZipFile(adapter) as outer:
            contents = single((n for n in outer.namelist() if re.fullmatch(r"lib/adapter-base(?:-[^/]+)?[.]jar", n)),
                              "core adapter's nested API jar")
            api = output / "adapter-base.jar"
            api.write_bytes(outer.read(contents))
        classes = output / "classes"
        classes.mkdir()
        self.run("probe-compile", [str(self.jdk_bin / "javac"), "--release", "21", "-proc:none",
                                  str(HERE / "KeepLocalWorkbenchTest.java"), str(HERE / "DecoratorPreferencesSmoke.java"),
                                  "-cp", os.pathsep.join([str(api), str(eclipse / "plugins" / "*")]),
                                  "-d", str(classes), str(HERE / "EclipseLinuxSmoke.java"),
                                  str(HERE / "CommitSelectionSmoke.java"), str(HERE / "SyncDecorationSmoke.java"),
                                  str(HERE / "SharingLocationSmoke.java"), str(HERE / "AnnotationEncodingSmoke.java"),
                                  str(HERE / "CheckoutApprovalSmoke.java")])
        jar = output / (PROBE + "_1.0.0.jar")
        self.run("probe-jar", [str(self.jdk_bin / "jar"), "cfm", str(jar), str(manifest),
                              "-C", str(output), plugin.name, "-C", str(classes), "."])
        stub = output / "fixture" / jar.name
        stub.parent.mkdir()
        extension = (
            '<extension point="org.tigris.subversion.clientadapter.wrapper">'
            f'<svnclient class="{PROBE}.EclipseLinuxSmoke$FixtureJavaHL" '
            'id="jp.updateit.subclipse.javahl.client" name="Test JavaHL"/>'
            '</extension>'
        )
        plugin.write_text(plugin.read_text(encoding="utf-8").replace("</plugin>", extension + "</plugin>"),
                          encoding="utf-8")
        self.run("probe-jar-fixture", [str(self.jdk_bin / "jar"), "cfm", str(stub), str(manifest),
                                      "-C", str(output), plugin.name, "-C", str(classes), "."])
        return jar, stub

    fragment_name = "jp.updateit.subclipse.javahl.linux.x86_64"
    platform_label = "Linux x86_64"

    def unpack_sdk(self, dest):
        # The official Eclipse archive must have been checked against its pinned digest.
        with tarfile.open(self.args.eclipse, "r:gz") as archive:
            archive.extractall(dest, filter="data")
        return (dest / "eclipse").resolve(strict=True)

    def client_library(self, native):
        return single(native.glob("libsvn_client-1.so.[0-9]"), "bundled libsvn_client")

    def verify_modules(self, mode, pid, native):
        libraries = set()
        for line in Path(f"/proc/{pid}/maps").read_text(encoding="utf-8").splitlines():
            parts = line.split(maxsplit=5)
            if len(parts) != 6 or not parts[5].startswith("/"):
                continue
            path = Path(parts[5])
            if not path.name.startswith(("libsvn", "liblibsvnjavahl", "svnjavahl")):
                continue
            if ".so" not in path.name:
                continue
            path = path.resolve(strict=True)
            require(path.parent == native, f"external JavaHL/libsvn: {path}")
            libraries.add(path)
        if mode == "broken":
            require(not libraries, f"unexpected fallback after missing client: {libraries}")
        else:
            require({native / "libsvnjavahl-1.so", self.client_library(native)} <= libraries,
                    f"bundled JNI/libsvn_client were not both mapped: {libraries}")
        for path in sorted(libraries):
            print(f"Mapped {path}", flush=True)

    def probe(self, mode, eclipse, jar, workspace, native_search=None, *, variant=""):
        label = mode + variant
        target = eclipse / "plugins" / jar.name
        shutil.copy2(jar, target)
        config = self.bundle_cfg(eclipse)
        rows = [row for row in config.read_text(encoding="utf-8").splitlines()
                if not row.startswith(PROBE + ",")]
        config.write_text("\n".join(rows + [f"{PROBE},1.0.0,plugins/{target.name},4,false"]) + "\n",
                          encoding="utf-8")
        core_version, _ = self.bundle(eclipse, CORE_BUNDLE)
        command = self.java_args(eclipse, native_search) + [
            "-clean", "-data", str(workspace), "-application", PROBE + ".run",
            mode, str(self.fixture), self.args.version, core_version,
        ]
        if mode.startswith("preferences-"):
            raw = self.run(label, command, cwd=eclipse)
        else:
            # A fresh process is needed: native-loaded classes cache success or failure.
            _, fragment = self.bundle(eclipse, self.fragment_name)
            native = (fragment / "native").resolve(strict=True)
            log = self.logs / (label + ".log")
            print(f"== {label}", flush=True)
            with log.open("wb") as out:
                with subprocess.Popen(command, cwd=eclipse, env=self.env, stdout=out,
                                      stderr=subprocess.STDOUT) as child:
                    try:
                        ready = self.fixture / (mode + ".ready")
                        until = time.monotonic() + 165
                        while child.poll() is None and not ready.exists() and time.monotonic() < until:
                            time.sleep(0.1)
                        require(ready.exists(), f"{mode} did not reach native verification; see {log}")
                        self.verify_modules(mode, child.pid, native)
                        (self.fixture / (mode + ".checked")).touch(exist_ok=False)
                        require(child.wait(timeout=40) == 0, f"{mode} application reported failure")
                    finally:
                        if child.poll() is None:
                            child.kill()
                            child.wait()
                        raw = log.read_text(encoding="utf-8", errors="replace")
                        print(raw, end="", flush=True)
        require(f"PASS SUBCLIPSE_ECLIPSE {mode}" in raw, f"{mode} success marker not found")

    def copy_installed(self, source, dest):
        target = dest / "eclipse"
        shutil.copytree(source, target)
        return target

    def verify_startup_diagnostic(self, eclipse, missing_library):
        workspace = self.root / "dependency-workbench"
        error_log = workspace / ".metadata" / ".log"
        command = self.java_args(eclipse) + [
            "-clean", "-data", str(workspace), "-application", "org.eclipse.ui.ide.workbench",
        ]
        evidence = "Install the runtime package that provides this library"
        output = self.logs / "dependency-workbench.log"
        with output.open("wb") as out:
            with subprocess.Popen(command, cwd=eclipse, env=self.env, stdout=out,
                                  stderr=subprocess.STDOUT) as child:
                try:
                    until = time.monotonic() + 90
                    while child.poll() is None and time.monotonic() < until:
                        if error_log.is_file():
                            log = error_log.read_text(encoding="utf-8", errors="replace")
                            if all(marker in log for marker in (missing_library, evidence,
                                                               "LinuxJavaHLStartup.earlyStartup")):
                                print("PASS: actual Eclipse startup reported the missing Linux JNI dependency",
                                      flush=True)
                                return
                        time.sleep(0.2)
                    raise RuntimeError("Workbench did not report the expected startup dependency error")
                finally:
                    if child.poll() is None:
                        child.terminate()
                        try:
                            child.wait(timeout=15)
                        except subprocess.TimeoutExpired:
                            child.kill()
                            child.wait()
                    print(output.read_text(encoding="utf-8", errors="replace")[-5000:], flush=True)
                    if error_log.is_file():
                        print(error_log.read_text(encoding="utf-8", errors="replace")[-5000:], flush=True)

    def verify_preference_failures(self, fresh, jar, stub):
        eclipse = self.copy_installed(fresh, self.root / "preferences-fixture")
        # Only the isolated test copy loses the real JavaHL extension.
        cfg = self.bundle_cfg(eclipse)
        rows = cfg.read_text(encoding="utf-8").splitlines()
        excluded = {"jp.updateit.subclipse.javahl", self.fragment_name}
        require(excluded <= {row.split(",", 1)[0] for row in rows}, "missing test fixture inputs")
        cfg.write_text("\n".join(row for row in rows if row.split(",", 1)[0] not in excluded) + "\n",
                       encoding="utf-8")
        self.probe("preferences-empty", eclipse, jar, self.root / "preferences-empty-workspace")
        for mode in ("preferences-unavailable", "preferences-null", "preferences-linkage"):
            self.probe(mode, eclipse, stub, self.root / (mode + "-workspace"))

    def execute(self):
        fresh = self.unpack_sdk(self.root / "fresh")
        candidate = p2_location(self.args.site)
        if self.args.unified_site:
            from unified_choices import install
            install(self, fresh)
        else:
            self.director("fresh-install", fresh, "-repository", candidate,
                          "-installIU", CORE_IU + "," + self.args.feature)
            self.installed_root("fresh-list", fresh, CORE_IU)
        jar, stub = self.build_probe(fresh)
        self.probe("fresh", fresh, jar, self.root / "fresh-workspace")
        self.verify_preference_failures(fresh, jar, stub)
        # Use a second fresh process and profile. Deliberately remove only the fragment's
        # client library; keep a complete, valid native alternative on java.library.path.
        broken = self.copy_installed(fresh, self.root / "broken")
        _, fragment = self.bundle(broken, self.fragment_name)
        native = fragment / "native"
        alternative = self.root / "available-alternative"
        shutil.copytree(native, alternative)
        self.client_library(native).unlink()
        self.probe("broken", broken, jar, self.root / "broken-workspace", alternative)
        # Make the real Linux dynamic loader report a missing dependency without
        # changing system packages. These changes apply only to an isolated copy.
        missing = "libudi_test_missing_apr.so.0"
        dependency = self.copy_installed(fresh, self.root / "missing-dependency")
        _, fragment = self.bundle(dependency, self.fragment_name)
        jni = fragment / "native" / "libsvnjavahl-1.so"
        self.run("make-missing-dependency",
                 ["patchelf", "--replace-needed", "libapr-1.so.0", missing, str(jni)])
        self.verify_startup_diagnostic(dependency, missing)
        self.fixture = self.root / "fixture-missing-dependency"
        self.fixture.mkdir()
        self.probe("broken", dependency, jar, self.root / "missing-dependency-workspace", alternative,
                   variant="-missing-dependency")
        print(f"PASS: {self.platform_label} fresh p2 installs, JavaHL operations, and no fallback")


def main():
    require(platform.system() == "Linux" and platform.machine() == "x86_64",
            "A native Linux x86_64 runner is required")
    p = argparse.ArgumentParser(description=__doc__)
    for key in ("site", "work", "eclipse"):
        p.add_argument("--" + key, type=Path, required=True)
    p.add_argument("--unified-site", action="store_true")
    args = p.parse_args()
    args.feature = "jp.updateit.subclipse.javahl.linux.feature.group"
    args.version = "1.15.0"
    Runner(args).execute()


if __name__ == "__main__":
    main()
