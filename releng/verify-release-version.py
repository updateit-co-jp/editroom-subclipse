# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Verify the p2, feature and OSGi versions in a tagged release archive."""
import argparse
from io import BytesIO
import re
from xml.etree import ElementTree as ET
from zipfile import ZipFile

CORE = "jp.updateit.subclipse"
HOST = CORE + ".javahl"
VARIANTS = {
    "standard": None,
    "dropins": None,
    "linux": "linux",
    "windows": "win32",
    "macos": "macosx",
    "unified": None,
}


def matches_subject(identifier):
    return identifier == CORE or identifier.startswith(CORE + ".")


def expected_version(identifier, product, vendor, kind):
    if kind == "bundle" and (identifier == HOST or identifier.startswith(HOST + ".")):
        return vendor
    return product


def verify(path, product, variant):
    qualifier = product.rsplit(".", 1)[1]
    vendor = "1.15.0." + qualifier
    platforms = ("linux", "win32", "macosx") if variant == "unified" else (
        (VARIANTS[variant],) if VARIANTS[variant] else ())
    addons = tuple(f"{HOST}.{platform}" for platform in platforms)
    prefixes = ("plugins/", "features/") if variant != "dropins" else (
        "subclipse/eclipse/plugins/", "subclipse/eclipse/features/")
    built = {}
    with ZipFile(path) as archive:
        for name in archive.namelist():
            if not name.endswith(".jar") or not name.startswith(prefixes):
                continue
            with ZipFile(BytesIO(archive.read(name))) as jar:
                if "feature.xml" in jar.namelist():
                    root = ET.fromstring(jar.read("feature.xml"))
                    identifier, version, kind = root.get("id"), root.get("version"), "feature"
                else:
                    manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n", "\n").replace("\n ", "")
                    lines = dict(s.split(": ", 1) for s in manifest.splitlines() if ": " in s)
                    identifier = lines["Bundle-SymbolicName"].partition(";")[0]
                    version, kind = lines["Bundle-Version"], "bundle"
                if not matches_subject(identifier):
                    continue
                assert identifier not in built, f"{path}: duplicate {identifier}"
                assert version == expected_version(identifier, product, vendor, kind), (identifier, version, product, vendor)
                basename = name.rsplit("/", 1)[1]
                assert basename == f"{identifier}_{version}.jar", (identifier, version, basename)
                built[identifier] = kind, version

        assert built.get(CORE) == ("feature", product), f"{path}: missing main product feature"
        for bundle in ("core", "ui", "merge"):
            assert built.get(f"{CORE}.{bundle}") == ("bundle", product), f"{path}: missing {bundle}"
        if variant in ("standard", "unified"):
            for suffix in ("graph", "mylyn"):
                assert built.get(f"{CORE}.{suffix}.feature") == ("feature", product), f"{path}: missing {suffix} feature"
        if variant == "unified":
            for identifier in (f"{CORE}.install", f"{HOST}.optional"):
                assert built.get(identifier) == ("feature", product), f"{path}: missing {identifier}"
        if addons:
            for addon in addons:
                assert built.get(addon) == ("feature", product), f"{path}: missing platform integration feature"
            assert built.get(HOST) == ("bundle", vendor), f"{path}: missing pinned JavaHL host"
        else:
            assert HOST not in built, f"{path}: native JavaHL outside a same-platform site"
        if variant != "dropins":
            with ZipFile(BytesIO(archive.read("content.jar"))) as content:
                units = ET.fromstring(content.read("content.xml")).findall("units/unit")
            for identifier, (kind, version) in built.items():
                group = identifier + ".feature.group" if kind == "feature" else identifier
                versions = [u.get("version") for u in units if u.get("id") == group]
                assert versions == [version], f"{path}: {group} p2 version mismatch: {versions}"
            for addon in addons:
                group, = (u for u in units if u.get("id") == addon + ".feature.group")
                requires = {e.get("name") for e in group.findall("requires/required")}
                assert CORE + ".feature.group" in requires and HOST in requires, f"{path}: broken integration requirements"
    print(f"PASS {variant} product {product}, {len(built)} product units; JavaHL vendor {vendor if addons else 'not bundled'}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("product")
    parser.add_argument("variant", choices=VARIANTS)
    args = parser.parse_args()
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+\.[A-Za-z0-9_-]+", args.product):
        parser.error("release product version must have an explicit OSGi qualifier")
    verify(args.archive, args.product, args.variant)
