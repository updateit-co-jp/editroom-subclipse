# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Classify a release or tagless rehearsal; only dev5 waives the native test matrix."""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

VERSION = r"v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
PREVIEW = r"[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*"


def product_base():
    path = Path(__file__).resolve().parent / "subclipse.configuration/pom.xml"
    version = ET.parse(path).getroot().findtext("{*}version", "")
    match = re.fullmatch(rf"({VERSION[1:]})-SNAPSHOT", version)
    if not match:
        raise ValueError(f"invalid product version in {path.name}: {version}")
    return match[1]


def plan(tag, base=None):
    match = re.fullmatch(rf"({VERSION})(?:-({PREVIEW}))?", tag)
    if not match:
        raise ValueError(f"invalid release tag: {tag}")
    product, label = match[1][1:], match[2]
    if base is not None and product != base:
        raise ValueError(f"tag {tag} must match the source product version {base}")
    if label and label.lower() == "release":
        raise ValueError("release is reserved for stable OSGi builds")
    # OSGi qualifiers do not permit dots; SemVer tags do not permit underscores.
    qualifier = label.replace(".", "_") if label else "release"
    legacy_preview = tag == "v5.0.0-dev5"
    return {
        "prerelease": bool(label),
        "native-previews": legacy_preview,
        "native-test-waived": legacy_preview,
        "unified-preview": bool(label) and not legacy_preview,
        "qualifier": qualifier,
        "product-version": f"{product}.{qualifier}",
    }


if __name__ == "__main__":
    if sys.argv[1:] == ["--test"]:
        keys = ("prerelease", "native-previews", "native-test-waived", "unified-preview")
        for tag, expected in [
            ("v5.0.0", (False, False, False, False)),
            ("v5.0.0-dev5", (True, True, True, False)),
            ("v5.0.0-dev6", (True, False, False, True)),
            ("v5.0.0-dev50", (True, False, False, True)),
            ("v5.1.0-dev5", (True, False, False, True)),
            ("v5.0.0-RC.1", (True, False, False, True)),
        ]:
            assert tuple(plan(tag)[key] for key in keys) == expected
        try:
            plan("main")
        except ValueError:
            pass
        else:
            raise AssertionError("branch name accepted as a release tag")
        assert plan("v5.0.0-dev5", "5.0.0")["product-version"] == "5.0.0.dev5"
        assert plan("v5.0.0", "5.0.0")["product-version"] == "5.0.0.release"
        assert plan("v5.0.0-RC.1", "5.0.0")["product-version"] == "5.0.0.RC_1"
        try:
            plan("v5.0.1-dev5", "5.0.0")
        except ValueError:
            pass
        else:
            raise AssertionError("tag with wrong product base accepted")
        print("PASS release policy: exact dev5 exception, unified next preview tests, stable restrictions, version mapping")
    else:
        for key, value in plan(sys.argv[1], product_base()).items():
            print(f"{key}={str(value).lower() if isinstance(value, bool) else value}")
