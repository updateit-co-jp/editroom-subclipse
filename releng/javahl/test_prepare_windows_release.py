# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import prepare_windows_release as prepare


def write_zip(entries):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as z:
        for n, data in entries.items():
            z.writestr(n, data)
    return out.getvalue()

def archive(**kwargs):
    data = {prepare.API: b"api", "native/libsvnjavahl-1.dll": b"jni",
            "LICENSE": b"license", "NOTICE": b"notice", "PROVENANCE.md": b"origin"}
    data["SHA256SUMS"] = "".join(
        f"{prepare.digest(v)}  {k}\n" for k, v in data.items() if "/" in k).encode()
    data.update(kwargs)
    return write_zip(data)

class PrepareTest(unittest.TestCase):
    def test_archive(self):
        self.assertEqual(prepare.unpack(archive())[prepare.API], b"api")

    def test_bad_checksums(self):
        for entries in ({prepare.API: b"different"}, {"native/extra.dll": b"extra"},
                        {"SHA256SUMS": b"broken\n"}):
            with self.subTest(entries=entries), self.assertRaises(ValueError):
                prepare.unpack(archive(**entries))

    def test_bad_layout(self):
        for path in ("lib/../svn-javahl.jar", "native/notes.txt", "native/LIBSVNJAVAHL-1.dll"):
            with self.subTest(path=path), self.assertRaises(ValueError):
                prepare.unpack(archive(**{path: b"new file"}))

    @staticmethod
    def config(root, pin):
        conf = root / "releng/javahl"
        conf.mkdir(parents=True, exist_ok=True)
        (conf / "javahl-release.properties").write_text(
            f"repo=updateit-co-jp/udi-javahl\ntag=v1.15.0\nsha256.windows-x86_64={pin}\n")

    def test_release_and_pre_release_refuse_manifest_repair_input(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            self.config(root, prepare.MISSING_OSGI_ZIP)
            for mode in ("release", "prerelease"):
                with self.subTest(mode=mode), self.assertRaisesRegex(ValueError, "manifest-repair-only"):
                    prepare.prepare(root, root / "not-read.zip", mode)

    def test_release_stage_requires_exact_input_but_no_approval_url(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "input.zip"
            source.write_bytes(archive())
            self.config(root, "0" * 64)
            with self.assertRaisesRegex(ValueError, "SHA-256 does not match"):
                prepare.prepare(root, source, "release")
            self.config(root, prepare.digest(source.read_bytes()))
            with patch.object(prepare, "check_api") as check_api, patch.object(prepare, "stage") as stage:
                prepare.prepare(root, source, "release")
                check_api.assert_called_once()
                stage.assert_called_once()

    def test_patch_preserves_non_manifest_entries_and_rejects_other_jars(self):
        data = b'class-file-bytes'
        old = write_zip({prepare.MANIFEST: b"Manifest-Version: 1.0\r\n\r\n",
                         "org/apache/subversion/javahl/SVNClient.class": data})
        with self.assertRaises(ValueError):
            prepare.candidate_api(old)
        with patch.object(prepare, "MISSING_OSGI_JAR", prepare.digest(old)):
            modified = prepare.candidate_api(old)
            self.assertEqual(modified, prepare.candidate_api(old))
        with zipfile.ZipFile(io.BytesIO(modified)) as z:
            self.assertIn(b"Bundle-Version: 1.15.0", z.read(prepare.MANIFEST))
            self.assertEqual(z.read("org/apache/subversion/javahl/SVNClient.class"), data)

if __name__ == "__main__":
    unittest.main()
