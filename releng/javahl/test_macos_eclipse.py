#!/usr/bin/env python3
# Copyright (c) 2026 udi-subclipse contributors.
# SPDX-License-Identifier: EPL-1.0
"""Exercise the actual p2/JavaHL entry points on one native Cocoa Eclipse platform."""
import argparse
import os
from pathlib import Path
import platform
import re
import subprocess

from test_windows_eclipse import Runner, require, single


class CocoaRunner(Runner):
    def __init__(self, args):
        super().__init__(args)
        self.fragment_name = "jp.updateit.subclipse.javahl.macosx." + args.arch
        self.platform_label = "macOS " + args.arch
        for name in list(self.env):
            if name.startswith("DYLD_"):
                del self.env[name]
        self.env["PATH"] = os.pathsep.join([str(self.jdk_bin), "/usr/bin", "/bin", "/usr/sbin", "/sbin"])
        self.env["TMPDIR"] = str(self.tmp)

    def copy_app(self, app, dest):
        dest.mkdir()
        copy = dest / "Eclipse.app"
        subprocess.run(["/usr/bin/ditto", str(app), str(copy)], check=True)
        return (copy / "Contents/Eclipse").resolve(strict=True)

    def unpack_sdk(self, dest):
        return self.copy_app(self.args.eclipse.resolve(strict=True), dest)

    def copy_installed(self, source, dest):
        return self.copy_app(source.parent.parent, dest)

    def java_args(self, eclipse, native_search=None):
        cmd = super().java_args(eclipse, native_search)
        # Cocoa requires SWT to use the process's original (AppKit) thread.
        cmd.insert(1, "-XstartOnFirstThread")
        return cmd

    def client_library(self, native):
        return single(native.glob("libsvn_client-1*.dylib"), "bundled libsvn_client")

    def verify_modules(self, mode, pid, native):
        # Query the live IDE JVM, not paths from the input manifest or build process.
        result = subprocess.run([str(self.jdk_bin / "jcmd"), str(pid), "VM.dynlibs"],
                                env=self.env, text=True, capture_output=True, check=True, timeout=15)
        rows = result.stdout.splitlines()
        require("Dynamic libraries:" in rows, "missing VM.dynlibs inventory")
        expected = {p.name for p in native.glob("*.dylib")}
        require(expected, "no dylibs found in the p2 fragment")
        mapped = set()
        forbidden = ("/opt/homebrew/", "/opt/local/", "/usr/local/Cellar/",
                     "/usr/local/opt/", "/usr/local/lib/")
        for line in rows[rows.index("Dynamic libraries:") + 1:]:
            if not line.strip():
                continue
            _, sep, value = line.partition("\t")
            require(sep and value.strip() and "\t" not in value, "unrecognized VM.dynlibs record")
            path = Path(value.strip())
            require(not str(path).startswith(forbidden), f"Homebrew/MacPorts runtime loaded: {path}")
            # SWT can load Apple SQLite separately from the JavaHL copy. Its path
            # is in the dyld shared cache and may not exist as a standalone file.
            # It never satisfies the requirement to map the fragment's own SQLite.
            if path == Path("/usr/lib/libsqlite3.dylib"):
                print("Mapped Apple shared-cache SQLite (not a JavaHL dependency)", flush=True)
                continue
            is_svn = path.name.startswith(("libsvn", "liblibsvnjavahl", "svnjavahl"))
            if path.name in expected or (is_svn and path.suffix in (".dylib", ".jnilib")):
                path = path.resolve(strict=True)
                require(path.parent == native, f"external JavaHL dependency: {path}")
                mapped.add(path.name)
                print(f"Mapped {path}", flush=True)
        if mode == "broken":
            require(not mapped, f"unexpected fallback after missing client: {mapped}")
        else:
            require(expected == mapped, f"missing dylibs from p2 fragment: {sorted(expected - mapped)}")
            print(f"PASS: all {len(mapped)} bundled dylibs loaded from p2; no Homebrew/MacPorts runtime",
                  flush=True)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for key in ("site", "work", "legacy", "eclipse"):
        p.add_argument("--" + key, type=Path, required=True)
    p.add_argument("--https-tools", type=Path, help="MacPorts server tools on the CI runner only")
    p.add_argument("--legacy-svnkit", type=Path)
    p.add_argument("--legacy-dev2", type=Path)
    p.add_argument("--legacy-dev3", type=Path)
    p.add_argument("--arch", choices=("aarch64", "x86_64"), required=True)
    args = p.parse_args()
    machine = {"aarch64": "arm64", "x86_64": "x86_64"}[args.arch]
    require(platform.system() == "Darwin" and platform.machine() == machine, "wrong runner CPU/OS")
    # Reject Rosetta: uname and a translated JVM alone cannot prove a native Intel host.
    translated = subprocess.run(["/usr/sbin/sysctl", "-in", "sysctl.proc_translated"],
                                text=True, capture_output=True, check=True)
    require(translated.stdout.strip() in ("", "0"), "Rosetta-translated test process")
    java = Path(os.environ["JAVA_HOME"]) / "bin/java"
    details = subprocess.run([str(java), "-XshowSettings:properties", "-version"], text=True,
                             capture_output=True, check=True).stderr
    require(re.search(r"(?m)^\s*os\.arch = " + args.arch + r"\s*$", details), "wrong JVM architecture")
    args.feature = "jp.updateit.subclipse.javahl.macosx.feature.group"
    args.version = "1.15.0"
    CocoaRunner(args).execute()


if __name__ == "__main__":
    main()
