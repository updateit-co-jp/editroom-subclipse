#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Exercise the release launcher, not Eclipse: simulate tool and candidate boundaries."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "releng/javahl/test-local-mac-arm64.sh"


class LocalMacLauncherTest(unittest.TestCase):
    def trial(self, mode):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            fake = tmp / "bin"
            fake.mkdir()

            def command(path, body):
                path.write_text("#!/bin/sh\nset -eu\n" + body + "\n")
                path.chmod(0o700)

            command(fake / "uname", 'case "$1" in -s) echo Darwin;; -m) echo arm64;; esac')
            command(fake / "sw_vers", 'echo 15.7')
            for major in ("21", "25"):
                bindir = tmp / major / "bin"
                bindir.mkdir(parents=True)
                command(bindir / "java", f'echo "java.specification.version = {major}" >&2; echo "os.arch = aarch64" >&2')
            # The wrapper selects a real tag object and extracts the matching test sources.
            repo = tmp / "repo"
            scripts = repo / "releng/javahl"
            scripts.mkdir(parents=True)
            wrapper = scripts / SCRIPT.name
            wrapper.write_bytes(SCRIPT.read_bytes())
            (scripts / "test_macos_eclipse.py").write_text("unused")
            (scripts / "test-mac-commit-input.sh").write_text(
                'test -f "$1" && test "$JAVA_HOME" = "$JAVA25_HOME" || exit 7\n'
                'echo keyboard >>"$CALLS"\n[[ $MODE != keyboard-fail ]]')
            def git(*args):
                return subprocess.check_output(["git", "-C", str(repo), *args], text=True).strip()
            git("init", "-q")
            git("add", ".")
            git("-c", "user.name=test", "-c", "user.email=test@example.test",
                "commit", "-qm", "fixture")
            git("tag", "v5.0.0.release")
            sha = git("rev-parse", "HEAD")
            command(fake / "gh", '''
case "$1" in
  api) event=push; test "$MODE" != pr || event=pull_request
       printf '%s\t.github/workflows/build.yml\tv5.0.0.release\t%s\tupdateit-co-jp/editroom-subclipse\n' "$event" "$SHA";;
  run) mkdir artifact; printf hello >artifact/candidate.zip; echo "$SHA" >artifact/source.sha
       test "$MODE" != source-bad || echo fff >artifact/source.sha
       printf '%s  candidate.zip\n' "$DIGEST" >artifact/candidate.sha256
       test "$MODE" != sha-bad || printf corrupt >artifact/candidate.zip;;
esac''')
            command(fake / "curl", 'echo fake > "$5"')
            # Use the real candidate SHA check; 4.36 DMG is only a simulated download.
            command(fake / "shasum",
                    'if [ "$2" = 512 ]; then cat >/dev/null; else exec /usr/bin/shasum "$@"; fi')
            command(fake / "hdiutil", 'if [ "$1" = attach ]; then mkdir -p cocoa-mount/Eclipse.app; fi')
            command(fake / "python3.13", 'test "$JAVA_HOME" = "$JAVA21_HOME"\n'
                    'test "$2" = "$RUNNER_TEMP/src/releng/javahl/test_macos_eclipse.py"\n'
                    'echo javahl >> "$CALLS"; test "$MODE" != javahl-fail')
            calls = tmp / "calls"
            env = dict(os.environ, PATH=str(fake) + ":" + os.environ["PATH"],
                       SHA=sha, DIGEST=hashlib.sha256(b"hello").hexdigest(), MODE=mode,
                       JAVA21_HOME=str(tmp / "21"), JAVA25_HOME=str(tmp / "25"),
                       CALLS=str(calls), TMPDIR=str(tmp))
            result = subprocess.run(["bash", str(wrapper), "42"], env=env,
                                    text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            return result.returncode, result.stdout, calls.read_text().splitlines() if calls.exists() else []

    def test_release_boundary_and_result(self):
        for mode, expected in (("ok", ["javahl", "keyboard"]), ("pr", []),
                               ("source-bad", []), ("sha-bad", []),
                               ("javahl-fail", ["javahl"]), ("keyboard-fail", ["javahl", "keyboard"])):
            with self.subTest(mode=mode):
                status, text, calls = self.trial(mode)
                self.assertEqual(calls, expected, text)
                self.assertEqual(status == 0, mode == "ok", text)
                self.assertEqual("PASS LOCAL" in text, mode == "ok", text)

    def test_ci_parity(self):
        workflow = (ROOT / ".github/workflows/unified-runtime.yml").read_text()
        script = SCRIPT.read_text()
        for value in ("test_macos_eclipse.py", "--unified-site", "test-mac-commit-input.sh",
                      "R-4.36-202505281830", "eac052591813838c7c4ef03a25805a0f9fa0526e8b291173b638d745aec15c3f33d59cf98bf7c7104d77d11a3811d22d5cb609a0862250183564e134fdc4da34"):
            self.assertIn(value, workflow)
            self.assertIn(value, script)


if __name__ == "__main__":
    unittest.main()
