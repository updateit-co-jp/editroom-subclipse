# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

import hashlib
from pathlib import Path
import sys
import tempfile
import unittest
from xml.etree import ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "javahl"))
from check_stable_distribution import check  # noqa: E402
from verify_unified_preview import check_artifact_properties  # noqa: E402

WIN, ARM, INTEL = (c * 64 for c in "123")
RECORD = "https://github.com/updateit-co-jp/editroom-subclipse/issues/1#issuecomment-1"


class StableApprovalTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.directory = Path(tmp.name)
        self.write("javahl-release.properties", f"""repo=updateit-co-jp/udi-javahl
tag=v1.15.0
sha256.windows-x86_64={WIN}
sha256.macos-aarch64={ARM}
sha256.macos-x86_64={INTEL}
""")
        self.approve_windows()
        self.approve_macos()

    def write(self, name, content):
        (self.directory / name).write_text(content, encoding="ascii")

    def approve_windows(self, pin=WIN, record=RECORD):
        self.write("windows-distribution.properties",
                   f"approved.sha256={pin}\napproval.record={record}\n")

    def approve_macos(self, arm=ARM, intel=INTEL, record=RECORD):
        self.write("macos-distribution.properties",
                   f"approved.sha256.macos-aarch64={arm}\n"
                   f"approved.sha256.macos-x86_64={intel}\napproval.record={record}\n")

    def test_exact_approval_for_three_platforms(self):
        check(self.directory)
        self.approve_windows(record=RECORD.replace("editroom-subclipse", "udi-subclipse"))
        check(self.directory)

    def test_missing_or_stale_windows_approval_blocks_stable(self):
        for pin, record in (("", ""), ("4" * 64, RECORD), (WIN, "no review link")):
            with self.subTest(pin=pin, record=record):
                self.approve_windows(pin, record)
                with self.assertRaisesRegex(ValueError, "Windows redistribution"):
                    check(self.directory)

    def test_missing_or_stale_macos_approval_blocks_stable(self):
        for arm, intel, record, message in (("", INTEL, RECORD, "macos-aarch64"),
                                           (ARM, "4" * 64, RECORD, "macos-x86_64"),
                                           (ARM, INTEL, "", "no reviewed approval record")):
            with self.subTest(arm=arm, intel=intel, record=record):
                self.approve_macos(arm, intel, record)
                with self.assertRaisesRegex(ValueError, message):
                    check(self.directory)


class FinalArtifactMetadataTest(unittest.TestCase):
    @staticmethod
    def artifact(data):
        artifact = ET.Element("artifact")
        props = ET.SubElement(artifact, "properties")
        for name, value in {
            "artifact.size": str(len(data)),
            "download.size": str(len(data)),
            "download.checksum.sha-256": hashlib.sha256(data).hexdigest(),
            "download.checksum.sha-512": hashlib.sha512(data).hexdigest(),
        }.items():
            ET.SubElement(props, "property", name=name, value=value)
        return artifact

    def test_repacked_payload_needs_both_new_sizes_and_digests(self):
        original, repacked = b"fixture archive", b"fixture archive with additional bytes"
        key = ("osgi.bundle", "fixture.bundle", "5.0.0.release")
        old = self.artifact(original)
        check_artifact_properties(old, key, original)
        with self.assertRaisesRegex(ValueError, "artifact.size"):
            check_artifact_properties(old, key, repacked)
        new = self.artifact(repacked)
        check_artifact_properties(new, key, repacked)
        for name, message in (("download.size", "download.size"),
                              ("download.checksum.sha-256", "SHA-256"),
                              ("download.checksum.sha-512", "SHA-512")):
            with self.subTest(name=name):
                partial = self.artifact(repacked)
                partial.find(f"properties/property[@name='{name}']").set(
                    "value", old.find(f"properties/property[@name='{name}']").get("value"))
                with self.assertRaisesRegex(ValueError, message):
                    check_artifact_properties(partial, key, repacked)


if __name__ == "__main__":
    unittest.main()
