# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

import hashlib
from io import BytesIO
from pathlib import Path
import sys
import unittest
from xml.etree import ElementTree as ET
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "javahl"))
from stage_native import NOTICES  # noqa: E402
from verify_unified_preview import check_artifact_properties, checksums  # noqa: E402


class FinalNativeNoticesTest(unittest.TestCase):
    @staticmethod
    def fragment(entries):
        host = {"lib/svn-javahl.jar": b"API"}
        sums = "".join(f"{hashlib.sha256(data).hexdigest()}  {path}\n"
                       for path, data in sorted({**host, **entries}.items()))
        buffer = BytesIO()
        with ZipFile(buffer, "w") as archive:
            for path, data in entries.items():
                archive.writestr(path, data)
            archive.writestr("native/SHA256SUMS", sums)
        return host, buffer.getvalue()

    def test_final_site_has_all_native_license_notices(self):
        entries = {f"native/{name}": name.encode() for name in NOTICES}
        host, fragment = self.fragment(entries)
        checksums(lambda _: fragment, "fixture.jar", host)

    def test_recomputed_hashes_do_not_excuse_missing_or_blank_notices(self):
        for name in NOTICES:
            path = f"native/{name}"
            for include_empty in (False, True):
                with self.subTest(name=name, include_empty=include_empty):
                    entries = {f"native/{other}": other.encode() for other in NOTICES if other != name}
                    if include_empty:
                        entries[path] = b" \n"
                    host, fragment = self.fragment(entries)
                    with self.assertRaisesRegex(ValueError, f"missing or empty bundled {path}"):
                        checksums(lambda _: fragment, "fixture.jar", host)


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
