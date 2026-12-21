# SPDX-License-Identifier: EPL-1.0

from io import BytesIO
from lzma import compress, decompress
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest
from xml.etree import ElementTree as ET
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "javahl"))

from hide_unified_internal_groups import GROUP_PROPERTY, INTERNAL, rewrite
from verify_unified_preview import OPTIONAL_JAVAHL, PRODUCT


class UnifiedVisibilityTest(unittest.TestCase):
    def test_rewrites_only_the_group_flags_in_every_metadata_format(self):
        names = INTERNAL | {PRODUCT, OPTIONAL_JAVAHL}
        xml = ("<?xml version='1.0' encoding='UTF-8'?>"
               "<?metadataRepository version='1.1.0'?>"
               "<repository><units>" + "".join(
                   f"<unit id='{name}' version='5.0.0.test'><properties>"
                   f"<property name='{GROUP_PROPERTY}' value='true'/></properties>"
                   f"<requires><required name='{PRODUCT}'/></requires></unit>" for name in sorted(names)
               ) + "</units></repository>").encode("utf-8")
        with TemporaryDirectory() as work:
            path = Path(work) / "site.zip"
            with BytesIO() as buffer:
                with ZipFile(buffer, "w") as jar:
                    jar.writestr("content.xml", xml)
                with ZipFile(path, "w") as site:
                    site.writestr("content.jar", buffer.getvalue())
                    site.writestr("content.xml.xz", compress(xml))
                    site.writestr("content.xml", xml)
                    site.writestr("artifacts.jar", "artifact metadata untouched")
                    site.writestr("plugins/payload.jar", "payload untouched")
            rewrite(path)
            with ZipFile(path) as site:
                edited = site.read("content.xml")
                self.assertIn(b"<?metadataRepository version='1.1.0'?>", edited)
                self.assertEqual(decompress(site.read("content.xml.xz")), edited)
                with ZipFile(BytesIO(site.read("content.jar"))) as jar:
                    self.assertEqual(jar.read("content.xml"), edited)
                self.assertEqual(site.read("artifacts.jar"), b"artifact metadata untouched")
                self.assertEqual(site.read("plugins/payload.jar"), b"payload untouched")
                before = ET.fromstring(xml)
                after = ET.fromstring(edited)
                for unit in after.findall("units/unit"):
                    flag = unit.find("properties/property")
                    self.assertEqual(flag.attrib["value"], "false" if unit.attrib["id"] in INTERNAL else "true")
                    flag.set("value", "true")
                self.assertEqual(ET.tostring(before), ET.tostring(after))


if __name__ == "__main__":
    unittest.main()
