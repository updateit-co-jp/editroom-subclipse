# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Record the original and shared Java API hashes without changing native libraries."""
import hashlib
from pathlib import Path
import sys

from prepare_macos_release import api_contents


def digest(file):
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def record(roots, inputs):
    common = roots / "svnapi.javahl/lib/svn-javahl.jar"
    for family, arch in (("windows", "win32.x86_64"), ("macos", "macosx.aarch64"),
                         ("macos", "macosx.x86_64")):
        original = inputs / f"{family}-host/svn-javahl.jar"
        if family == "macos" and api_contents(original) != api_contents(common):
            raise ValueError("the pinned Linux and macOS API JAR contents differ")
        original_hash, shared_hash = digest(original), digest(common)
        native = roots / f"svnapi.javahl.{arch}/native"
        provenance = native / "PROVENANCE.md"
        checksums = native / "SHA256SUMS"
        lines = checksums.read_text(encoding="ascii").splitlines()
        before = {"lib/svn-javahl.jar": original_hash, "native/PROVENANCE.md": digest(provenance)}
        present = {}
        for line in lines:
            value, name = line.split("  ", 1)
            if name in before:
                if name in present or value != before[name]:
                    raise ValueError(f"{arch}: existing checksum does not match {name}")
                present[name] = value
        if set(present) != set(before):
            raise ValueError(f"{arch}: missing original API/provenance checksum")
        with provenance.open("a", encoding="utf-8", newline="\n") as file:
            file.write("\n\n## Unified Subclipse preview repository\n\n"
                       f"- Platform input API JAR: SHA-256 `{original_hash}`.\n"
                       f"- Shared packaged API JAR: official Linux x86_64 JavaHL input, SHA-256 `{shared_hash}`.\n"
                       "- Platform native binaries are unchanged.\n")
        after = {"lib/svn-javahl.jar": shared_hash, "native/PROVENANCE.md": digest(provenance)}
        checksums.write_text("\n".join(f"{after[name]}  {name}" if name in after else line
                                        for line in lines for _, name in (line.split("  ", 1),)) + "\n",
                             encoding="ascii", newline="\n")
        print(f"{arch}: recorded the shared JavaHL API input ({shared_hash})")


if __name__ == "__main__":
    record(Path(__file__).resolve().parents[2] / "bundles", Path(sys.argv[1]))
