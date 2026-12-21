# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

from io import BytesIO
import lzma
from pathlib import Path
from runpy import run_path
import unittest
from zipfile import ZipFile


check_site = run_path(str(Path(__file__).resolve().parents[1] / "verify-svnkit-free.py"))["check_site"]


def jar(files):
    stream = BytesIO()
    with ZipFile(stream, "w") as archive:
        for name, content in files.items():
            archive.writestr(name, content)
    stream.seek(0)
    return stream


def site(content=b"<repository/>", artifacts=b"<repository/>", **files):
    metadata = {"content.jar": jar({"content.xml": content}).getvalue()}
    if artifacts is not None:
        metadata["artifacts.xml.xz"] = lzma.compress(artifacts)
    return jar({**metadata, **files})


class SiteCheck(unittest.TestCase):
    def test_clean_site_can_explain_removal_in_notices(self):
        candidate = site(
            content=b'<repository><property name="description" value="SVNKit was removed"/></repository>',
            **{"plugins/org.apache.subversion.javahl_1.15.0.jar": jar({
                "META-INF/MANIFEST.MF": "Bundle-SymbolicName: org.apache.subversion.javahl\r\n",
                "NOTICE": "This bundle replaces SVNKit.",
                "org/apache/subversion/javahl/SVNClient.class": "",
            }).getvalue()},
        )
        self.assertEqual(check_site(candidate), [])

    def test_detects_metadata_only_dependency_and_redirects(self):
        candidate = site(
            content=b'<repository><required name="org.tmatesoft.svnkit"/></repository>',
            artifacts=b'<repository><artifact id="org.tigris.subversion.clientadapter.svnkit"/></repository>',
            **{"compositeContent.xml": b'<repository><child location="https://example.org/svnkit-updates/"/></repository>'},
        )
        findings = check_site(candidate)
        for source in ("content.jar", "artifacts.xml.xz", "compositeContent.xml"):
            self.assertTrue(any(finding.startswith(source) for finding in findings), findings)

    def test_detects_artifact_mirror_urls_but_not_descriptive_properties(self):
        for key in ("p2.mirrorsURL", "p2.mirrorsBaseURL"):
            with self.subTest(key=key):
                candidate = site(artifacts=(
                    '<repository><properties>'
                    '<property name="description" value="SVNKit removed"/>'
                    f'<property name="{key}" value="https://example.org/svnkit-updates/"/>'
                    '</properties></repository>'
                ).encode())
                findings = check_site(candidate)
                self.assertEqual(len(findings), 1, findings)
                self.assertIn(f"artifacts.xml.xz <property {key}>", findings[0])

    def test_non_repository_xml_is_not_valid_p2_metadata(self):
        for name in ("content", "artifacts"):
            with self.subTest(name=name):
                with self.assertRaisesRegex(ValueError, "expected <repository>"):
                    check_site(site(**{name: b"<html><body>not a repository</body></html>"}))

    def test_detects_feature_import_and_folded_manifest_dependency(self):
        candidate = site(**{
            "features/a_1.0.0.jar": jar({
                "feature.xml": '<feature><requires><import plugin="org.tmatesoft.svnkit"/></requires></feature>',
            }).getvalue(),
            "plugins/a_1.0.0.jar": jar({
                "META-INF/MANIFEST.MF": "Import-Package: org.tmatesoft.sv\r\n n.core\r\n",
            }).getvalue(),
        })
        findings = check_site(candidate)
        self.assertTrue(any("features/a" in finding for finding in findings), findings)
        self.assertTrue(any("Import-Package" in finding for finding in findings), findings)

    def test_detects_renamed_transitive_jar_and_unadvertised_artifact(self):
        nested = jar({"org/tmatesoft/svn/core/SVNURL.class": ""}).getvalue()
        candidate = site(**{
            "plugins/a_1.0.0.jar": jar({"lib/dependency.jar": nested}).getvalue(),
            "plugins/org.tmatesoft.svnkit_1.8.12.jar": jar({}).getvalue(),
        })
        findings = check_site(candidate)
        self.assertTrue(any("lib/dependency.jar" in finding for finding in findings), findings)
        self.assertTrue(any("site archive entry" in finding for finding in findings), findings)

    def test_xml_metadata_supported(self):
        self.assertEqual(check_site(jar({
            "content.xml": "<repository/>", "artifacts.xml": "<repository/>",
        })), [])

    def test_missing_metadata_is_not_clean(self):
        with self.assertRaisesRegex(ValueError, "missing p2 metadata: artifacts"):
            check_site(site(artifacts=None))


if __name__ == "__main__":
    unittest.main()
