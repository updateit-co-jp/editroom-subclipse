# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Reject SVNKit dependencies and artifacts in a built Eclipse p2 site ZIP."""
import argparse
from io import BytesIO
import lzma
from pathlib import PurePosixPath
import re
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile


SVNKIT = re.compile(
    r"(?:(?<![a-z0-9])svnkit(?![a-z0-9])|org(?:[./])tmatesoft(?:[./])svn(?=$|[^a-z0-9_]))", re.IGNORECASE
)
METADATA = ("content", "artifacts", "compositeContent", "compositeArtifacts")
OSGI_HEADERS = {
    "bundle-symbolicname", "bundle-activator", "bundle-classpath", "fragment-host",
    "import-package", "dynamicimport-package", "export-package", "require-bundle",
    "require-capability", "provide-capability",
}
XML_REF_ATTRS = {
    "id", "namespace", "name", "plugin", "feature", "class", "point", "package",
    "location", "uri", "url", "filter", "match", "output", "classifier",
}


def record(findings, origin, value):
    match = SVNKIT.search(value)
    if match:
        findings.add(f"{origin}: {value}")


def check_xml(data, origin, findings, *, p2=False):
    root = ElementTree.fromstring(data)
    if p2 and root.tag != "repository":
        raise ValueError(f"{origin}: expected <repository>, got <{root.tag}>")
    for node in root.iter():
        if node.tag == "property":
            # Equinox IRepository mirrors are download locations, unlike names or licenses.
            name = node.get("name")
            if p2 and name in ("p2.mirrorsURL", "p2.mirrorsBaseURL"):
                record(findings, f"{origin} <property {name}>", node.get("value", ""))
            continue
        for key in node.attrib.keys() & XML_REF_ATTRS:
            record(findings, f"{origin} <{node.tag} {key}>", node.attrib[key])
        if node.tag in ("filter", "match") and node.text:
            record(findings, f"{origin} <{node.tag}>", node.text)


def check_manifest(data, origin, findings):
    unfolded = re.sub(r"\r?\n ", "", data.decode("utf-8"))
    for line in unfolded.splitlines():
        header, sep, value = line.partition(":")
        if sep and header.lower() in OSGI_HEADERS:
            record(findings, f"{origin} {header}", value.strip())


def check_jar(archive, origin, findings, depth=0):
    if depth > 6:
        raise ValueError(f"{origin}: nested JAR depth exceeds the inspection limit")
    for member in archive.infolist():
        if member.is_dir():
            continue
        name = member.filename
        where = f"{origin}!/{name}"
        if name.lower().endswith((".jar", ".class")):
            record(findings, origin, name)
        if name.lower().endswith(".jar"):
            with ZipFile(BytesIO(archive.read(member))) as nested:
                check_jar(nested, where, findings, depth + 1)
        elif name.upper() == "META-INF/MANIFEST.MF":
            check_manifest(archive.read(member), where, findings)
        elif name in ("plugin.xml", "fragment.xml", "feature.xml"):
            check_xml(archive.read(member), where, findings)


def check_site(site):
    findings = set()
    scanned = set()
    with ZipFile(site) as archive:
        for member in archive.infolist():
            if member.is_dir():
                continue
            name = member.filename
            for kind in METADATA:
                xml = f"{kind}.xml"
                if name == xml:
                    data = archive.read(member)
                elif name == f"{xml}.xz":
                    data = lzma.decompress(archive.read(member))
                elif name == f"{kind}.jar":
                    with ZipFile(BytesIO(archive.read(member))) as nested:
                        data = nested.read(xml)
                else:
                    continue
                check_xml(data, name, findings, p2=True)
                scanned.add(kind)
                break
            else:
                path = PurePosixPath(name)
                if path.parts[0] in ("plugins", "features"):
                    record(findings, "site archive entry", name)
                    if path.suffix.lower() == ".jar":
                        with ZipFile(BytesIO(archive.read(member))) as jar:
                            check_jar(jar, name, findings)
    missing = {"content", "artifacts"} - scanned
    if missing:
        raise ValueError(f"missing p2 metadata: {', '.join(sorted(missing))}")
    return sorted(findings)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("site_zip", help="ZIP generated under releng/update-site/target")
    args = parser.parse_args()
    try:
        findings = check_site(args.site_zip)
    except (BadZipFile, ElementTree.ParseError, KeyError, lzma.LZMAError, OSError, ValueError) as error:
        parser.exit(2, f"{args.site_zip}: could not inspect site: {error}\n")
    if findings:
        parser.exit(1, f"{args.site_zip}: SVNKit references found:\n" + "\n".join(findings) + "\n")
    print(f"{args.site_zip}: no SVNKit artifacts or declared dependencies found")


if __name__ == "__main__":
    main()
