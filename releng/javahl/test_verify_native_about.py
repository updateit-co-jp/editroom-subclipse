# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Regression tests for the packaged Windows/macOS About entries (no JNI)."""
from io import BytesIO
from pathlib import Path
import unittest
from xml.etree import ElementTree as ET
from zipfile import ZipFile

from verify_native_site import NOTICES, verify_about


ROOT = Path(__file__).resolve().parents[2]
PLATFORMS = {
    "macosx.aarch64": "macOS aarch64",
    "macosx.x86_64": "macOS x86_64",
    "win32.x86_64": "Windows x86_64",
}


def fixture(about, *, absent=None, empty=None):
    data = BytesIO()
    with ZipFile(data, "w") as archive:
        if about is not None:
            archive.writestr("about.html", about)
        for name in (*NOTICES, "SHA256SUMS"):
            if name != absent:
                archive.writestr("native/" + name, b"" if name == empty else b"synthetic fixture")
    return ZipFile(data)


def unit(unpacked="true"):
    return ET.fromstring("<unit><touchpointData><instructions>"
                         f'<instruction key="zipped">{unpacked}</instruction>'
                         "</instructions></touchpointData></unit>")


class NativeAboutTest(unittest.TestCase):
    def test_checked_in_about_and_packaging(self):
        for target, title in PLATFORMS.items():
            with self.subTest(target=target):
                path = ROOT / "bundles" / f"svnapi.javahl.{target}" / "about.html"
                about = path.read_bytes()
                self.assertIn(title, ET.fromstring(about).findtext("head/title"))
                with fixture(about) as fragment:
                    verify_about(fragment, unit(), target)
                with fixture(None) as fragment, self.assertRaisesRegex(ValueError, "About"):
                    verify_about(fragment, unit(), target)
                with fixture(about) as fragment, self.assertRaisesRegex(ValueError, "must unpack"):
                    verify_about(fragment, unit("false"), target)

    def test_each_packaged_link_and_document_is_required(self):
        target = "win32.x86_64"
        about = (ROOT / "bundles" / f"svnapi.javahl.{target}" / "about.html").read_bytes()
        for name in (*NOTICES, "SHA256SUMS"):
            link = f'href="native/{name}"'.encode()
            wrong = f'href="{name}"'.encode()
            self.assertEqual(about.count(link), 1, name)
            with self.subTest(document=name, case="wrong-relative-link"):
                with fixture(about.replace(link, wrong)) as fragment, self.assertRaisesRegex(ValueError, "About link"):
                    verify_about(fragment, unit(), target)
            with self.subTest(document=name, case="missing"):
                with fixture(about, absent=name) as fragment, self.assertRaisesRegex(KeyError, name):
                    verify_about(fragment, unit(), target)
            with self.subTest(document=name, case="empty"):
                with fixture(about, empty=name) as fragment, self.assertRaisesRegex(ValueError, "empty"):
                    verify_about(fragment, unit(), target)


if __name__ == "__main__":
    unittest.main()
