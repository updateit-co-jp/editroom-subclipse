# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Run with python3 -B releng/tests/test_site_images.py."""
from io import BytesIO
from pathlib import Path
import re
import sys
from tempfile import TemporaryDirectory
import unittest
import warnings
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import site_images as images


def archive(entries):
    output = BytesIO()
    with ZipFile(output, "w") as jar:
        for name, data in entries.items():
            jar.writestr(name, data)
    return output.getvalue()


class ImageInventory(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.source = Path(tmp.name)
        self.module = self.source / "bundles/subclipse.merge"
        self.files = {}
        self.old = {}
        self.new = {}
        self.save("META-INF/MANIFEST.MF", b"Bundle-SymbolicName: test.\r\n merge;singleton:=true\r\n")
        self.save("icons/a.gif", b"shared")

    def save(self, entry, data, target=None):
        path = self.module / entry
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        self.files[entry] = data
        index = self.old if target is None else target
        index[path.relative_to(self.source).as_posix()] = images.blob(data)

    def rows(self, directory="plugins"):
        site = archive({f"{directory}/test.merge_1.0.0.jar": archive(self.files)})
        return images.inventory(BytesIO(site), self.source, self.old, self.new)

    def test_dropins_layout_matches_p2_without_changing_the_archive_path(self):
        regular, = self.rows()
        dropins, = self.rows("subclipse/eclipse/plugins")
        self.assertEqual(dropins[0], "subclipse/eclipse/plugins/test.merge_1.0.0.jar")
        self.assertEqual(dropins[1:], regular[1:])

    def test_other_layouts_do_not_gain_source_attribution(self):
        for directory in ("other/eclipse/plugins", "plugins/tools", "subclipse/eclipse/plugins/tools",
                          "subclipse/eclipse/plugins/../plugins"):
            with self.subTest(directory=directory):
                row, = self.rows(directory)
                self.assertEqual(row[3], "-")
                self.assertEqual(row[-1], "source-gap")

    def test_each_path_even_when_bytes_match(self):
        self.save("icons/a-copy.GIF", b"shared")
        a, b = self.rows()
        self.assertEqual(a[2], b[2])
        self.assertNotEqual(a[3], b[3])
        self.assertEqual(a[-1], "needs-review")  # upstream, not independent clearance

    def test_unknown_or_changed_image(self):
        self.files["icons/a.gif"] = b"changed"
        self.assertEqual(self.rows()[0][-1], "source-gap")
        (self.module / "icons/a.gif").write_bytes(b"changed")
        self.assertEqual(self.rows()[0][-1], "unclassified")

    def test_reintroduced_under_another_name(self):
        self.old["bundles/subclipse.ui/icons/full/tortoise/old.gif"] = images.blob(b"shared")
        self.assertEqual(self.rows()[0][-1], "retired")

    def test_inner_jar_not_silently_skipped(self):
        self.files["lib/dependency.jar"] = archive({"inside.png": b"icon"})
        row = self.rows()[-1]
        self.assertIn("!lib/dependency.jar", row[0])
        self.assertEqual(row[-1], "source-gap")

    def test_missing_then_present_silk_credit(self):
        self.save("icons/checkmark.png", b"tick")
        row = self.rows()[-1]
        self.assertEqual(row[-1], "notice-gap")
        self.assertTrue(row[4].endswith("/tick.png"))
        credit = "Mark James checkmark.png"
        license_url = "https://creativecommons.org/licenses/by/2.5/"
        links = f'<a href="{license_url}">CC BY 2.5</a><a href="{row[4]}">original</a>'
        good = credit + links
        for about, status in ((good, "matched"), (credit + " " + license_url + " " + row[4], "notice-gap"),
                              (good.replace(f'href="{license_url}"', f'title="{license_url}"'), "notice-gap"),
                              (good.replace(f'href="{row[4]}"', f'href="elsewhere"> {row[4]} '), "notice-gap"),
                              (f"<!--{credit}-->{links}", "notice-gap"),
                              (f'<span title="{credit}">credit</span>{links}', "notice-gap"),
                              (f"<script>{credit}</script>{links}", "notice-gap"),
                              (credit + f'<template>{links}</template>', "notice-gap")):
            with self.subTest(about=about):
                self.files["about.html"] = about.encode()
                self.assertEqual(self.rows()[-1][-1], status)

    def test_graph_silk_notice_must_be_linked_and_intact_in_same_jar(self):
        self.module = self.source / "bundles/subclipse.graph"
        self.files = {}
        self.save("META-INF/MANIFEST.MF", b"Bundle-SymbolicName: test.graph\n")
        self.save("icons/chart_organisation.png", b"chart")
        url = self.rows()[0][4]
        notice = images.GRAPH_SILK_NOTICE
        credit = ('Mark James chart_organisation.png <a href="https://creativecommons.org/licenses/by/2.5/">CC BY</a>'
                  + f'<a href="{url}">original</a>').encode()
        link = f'<a href="{notice}">Silk</a>'.encode()
        original = (images.ROOT / "bundles/subclipse.graph/icons/readme.txt").read_bytes()
        for label, about, entries, status in (
                ("missing", credit + link, {}, "notice-gap"),
                ("old directory only", credit + link, {"icons/readme.txt": original}, "notice-gap"),
                ("changed", credit + link, {notice: original + b"!"}, "notice-gap"),
                ("not a link", credit + notice.encode(), {notice: original}, "notice-gap"),
                ("comment", credit + b"<!--" + link + b"-->", {notice: original}, "notice-gap"),
                ("present", credit + link, {notice: original}, "matched")):
            with self.subTest(label=label):
                files = {**self.files, "about.html": about, **entries}
                site = archive({"plugins/test.graph_1.0.0.jar": archive(files)})
                row, = images.inventory(BytesIO(site), self.source, self.old, self.new)
                self.assertEqual(row[-2:], ("about.html;" + notice, status))

    def test_generated_image_requires_pinned_svg_and_both_licenses(self):
        prefix = "icons/lucide/"
        origin = f"https://github.com/lucide-icons/lucide/blob/{images.LUCIDE}/icons/test.svg"
        self.save(prefix + "test.png", b"derived", self.new)
        self.assertEqual(self.rows()[-1][-1], "source-gap")
        svg = self.source / "releng/icon-source/lucide/test.svg"
        svg.parent.mkdir(parents=True)
        svg.write_bytes(b"source")
        self.new[svg.relative_to(self.source).as_posix()] = images.blob(b"source")
        self.save(prefix + "ATTRIBUTION.txt", origin.encode(), self.new)
        self.save(prefix + "LICENSE.lucide", b"ISC", self.new)
        self.save(prefix + "LICENSE.feather", b"MIT", self.new)
        names = ("ATTRIBUTION.txt", "LICENSE.lucide", "LICENSE.feather")
        notice_files = {name: self.files[prefix + name] for name in names}
        for folder in (prefix, "about_files/lucide/"):
            with self.subTest(folder=folder):
                self.files.update({folder + name: data for name, data in notice_files.items()})
                links = [f'<a href="{folder}{name}">{name}</a>' for name in names]
                self.files["about.html"] = "".join(links).encode()
                self.assertEqual(self.rows()[-1][-1], "matched")
                for i, name in enumerate(names):
                    for fake in (folder + name, "<!--" + links[i] + "-->",
                                 f'<a href="https://example.invalid/{folder}{name}">elsewhere</a>',
                                 f'<span data-path="{folder}{name}">not a link</span>'):
                        with self.subTest(name=name, fake=fake):
                            self.files["about.html"] = "".join(links[:i] + [fake] + links[i+1:]).encode()
                            self.assertEqual(self.rows()[-1][-1], "notice-gap")
                self.files["about.html"] = "".join(links).encode()
                del self.files[folder + "LICENSE.feather"]
                self.assertEqual(self.rows()[-1][-1], "notice-gap")

    def test_composite_icon_requires_its_svg_and_linked_notices(self):
        icons = images.composite_icons
        svg = self.source / icons.SOURCE / "subclipse.merge/a.svg"
        svg.parent.mkdir(parents=True)
        good = (b'<svg xmlns="http://www.w3.org/2000/svg" width="4" height="4" viewBox="0 0 4 4">'
                b'<g data-lucide="square" fill="#ff0000"><rect width="3" height="4"/></g></svg>')
        svg.write_bytes(good)
        self.files.clear()
        self.save("META-INF/MANIFEST.MF", b"Bundle-SymbolicName: test.merge\n")
        self.save("icons/a.png", icons.encode(*icons.pixels(good)))
        self.assertEqual(self.rows()[-1][-1], "notice-gap")
        self.save(icons.NOTICE, icons.attribution(self.source, "subclipse.merge"))
        self.assertIn(b"icons/a.png: square", self.files[icons.NOTICE])
        self.save("about_files/lucide/LICENSE.lucide", b"ISC")
        self.save("about_files/lucide/LICENSE.feather", b"MIT")
        links = [f'<a href="{f}">x</a>' for f in self.files if f.startswith("about_files/")]
        for i in range(len(links)):
            self.files["about.html"] = "".join(links[:i] + links[i + 1:]).encode()
            self.assertEqual(self.rows()[-1][-1], "notice-gap")
        self.files["about.html"] = "".join(links).encode()
        self.assertEqual(self.rows()[-1][-1], "matched")
        svg.write_bytes(good.replace(b"#ff0000", b"#00ff00"))
        self.assertEqual(self.rows()[-1][-1], "source-gap")

    def test_checked_in_composite_icons_are_current(self):
        icons = images.composite_icons
        sources = sorted((images.ROOT / icons.SOURCE).rglob("*.svg"))
        self.assertTrue(sources)
        for svg in sources:
            with self.subTest(svg=svg.name):
                self.assertTrue(icons.matches(icons.target_of(svg).read_bytes(), svg.read_bytes()))
        for folder in (images.ROOT / icons.SOURCE).iterdir():
            if folder.is_dir():
                notice = images.ROOT / "bundles" / folder.name / icons.NOTICE
                self.assertEqual(notice.read_bytes(), icons.attribution(images.ROOT, folder.name))

    def test_icon_paths_used_by_plugins_exist(self):
        for bundle in ("subclipse.ui", "subclipse.merge", "subclipse.graph"):
            root = images.ROOT / "bundles" / bundle
            for path in re.findall(r'icon="/?(icons/[^"]+)"', (root / "plugin.xml").read_text(encoding="utf-8")):
                with self.subTest(bundle=bundle, path=path):
                    self.assertTrue((root / path).is_file())

    def test_product_icon_must_match_its_svg(self):
        svg = self.source / images.product_icon.SOURCE
        good = (images.ROOT / images.product_icon.SOURCE).read_bytes()
        self.save("udi-subclipse.png", images.product_icon.render(good, 32))
        self.assertEqual(self.rows()[-1][-1], "source-gap")
        svg.parent.mkdir(parents=True)
        svg.write_bytes(good)
        self.assertEqual(self.rows()[-1][-1], "matched")
        svg.write_bytes(good.replace(b"#ffc45e", b"#ffffff"))
        self.assertEqual(self.rows()[-1][-1], "source-gap")

    def test_checked_in_product_icons_are_current(self):
        svg = (images.ROOT / images.product_icon.SOURCE).read_bytes()
        for path, size in images.product_icon.ICONS.items():
            with self.subTest(path=path):
                self.assertEqual((images.ROOT / path).read_bytes(), images.product_icon.render(svg, size))

    def test_subversive_notice_must_be_linked_in_same_jar(self):
        upstream = images.ROOT / "bundles/subclipse.ui"
        entry = "icons/full/subversive/annotate.gif"
        self.save(entry, (upstream / entry).read_bytes())
        for name in images.SUBVERSIVE_NOTICES:
            self.files[name] = (upstream / name).read_bytes()
        table = "about_files/subversive/ATTRIBUTION.html"
        link = f'<a href="{table}">Source and license</a>'
        for about, expected in ((link, "matched"), (table, "notice-gap"),
                                ("<!--" + link + "-->", "notice-gap"),
                                (f'<a href="elsewhere">{table}</a>', "notice-gap")):
            with self.subTest(about=about):
                self.files["about.html"] = about.encode()
                self.assertEqual(self.rows()[-1][-1], expected)

    def test_duplicate_entry_is_not_merged(self):
        site = BytesIO()
        with ZipFile(site, "w") as package, warnings.catch_warnings():
            warnings.filterwarnings("ignore", message="Duplicate name:")
            package.writestr("icon.png", b"first")
            package.writestr("icon.png", b"second")
        with self.assertRaisesRegex(ValueError, "duplicate ZIP entries"):
            images.inventory(site, self.source, self.old, self.new)

    def test_no_images_is_not_success(self):
        del self.files["icons/a.gif"]
        with self.assertRaisesRegex(ValueError, "no images"):
            self.rows()


if __name__ == "__main__":
    unittest.main()
