# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Classify a release or tagless rehearsal using fixed-width development qualifiers."""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

VERSION = r"v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
PREVIEW = r"[0-9A-Za-z-]+(?:\.[0-9A-Za-z-]+)*"
DEVELOPMENT = re.compile(r"dev[0-9]{3}")


def product_base():
    path = Path(__file__).resolve().parent / "subclipse.configuration/pom.xml"
    version = ET.parse(path).getroot().findtext("{*}version", "")
    match = re.fullmatch(rf"({VERSION[1:]})-SNAPSHOT", version)
    if not match:
        raise ValueError(f"invalid product version in {path.name}: {version}")
    return match[1]


def plan(tag, base=None):
    match = re.fullmatch(rf"({VERSION})(?:\.release|-({PREVIEW}))", tag)
    if not match:
        raise ValueError(f"expected vX.Y.Z.release or a pre-release tag: {tag}")
    product, label = match[1][1:], match[2]
    if base is not None and product != base:
        raise ValueError(f"tag {tag} must match the source product version {base}")
    if label and label.lower() == "release":
        raise ValueError("release is reserved for stable OSGi builds")
    development = bool(label and label.lower().startswith("dev"))
    if development and (not DEVELOPMENT.fullmatch(label) or label == "dev000"):
        raise ValueError(f"development release {tag} must end in -dev001 through -dev999")
    # OSGi qualifiers do not permit dots; SemVer tags do not permit underscores.
    qualifier = label.replace(".", "_") if label else "release"
    return {
        "prerelease": bool(label),
        "native-previews": False,
        "native-test-waived": False,
        "unified-p2": True,
        "dev-release": development,
        "qualifier": qualifier,
        "product-version": f"{product}.{qualifier}",
    }


if __name__ == "__main__":
    if sys.argv[1:] == ["--test"]:
        keys = ("prerelease", "native-previews", "native-test-waived", "unified-p2", "dev-release")
        for tag, expected in [
            ("v5.0.0.release", (False, False, False, True, False)),
            ("v5.0.0-dev001", (True, False, False, True, True)),
            ("v5.0.0-dev005", (True, False, False, True, True)),
            ("v5.0.0-dev011", (True, False, False, True, True)),
            ("v5.0.0-dev901", (True, False, False, True, True)),
            ("v5.0.0-dev999", (True, False, False, True, True)),
            ("v5.0.0-RC.1", (True, False, False, True, False)),
        ]:
            assert tuple(plan(tag)[key] for key in keys) == expected
        for tag in [
            "main", "v5.0.0", "v.5.0.0.release", "v5.0.0.relrease", "v5.0.0.RELEASE",
            "v5.0.1.release", "v5.0.0-release", "v5.0.0-dev000", "v5.0.0-dev1000",
            "v5.0.0-DEV011", "v5.0.0-dev011.1", "v5.0.0-dev", "v5.0.1-dev011",
            *(f"v5.0.0-dev{old}" for old in range(1, 11)),
        ]:
            try:
                plan(tag, "5.0.0")
            except ValueError:
                pass
            else:
                raise AssertionError(f"invalid or retired release tag accepted: {tag}")
        assert plan("v5.0.0-dev011", "5.0.0")["product-version"] == "5.0.0.dev011"
        assert plan("v5.0.0-dev901", "5.0.0")["product-version"] == "5.0.0.dev901"
        assert plan("v5.0.0.release", "5.0.0")["product-version"] == "5.0.0.release"
        assert plan("v5.0.0-RC.1", "5.0.0")["product-version"] == "5.0.0.RC_1"
        assert "RC_1" < "dev902" < plan("v5.0.0.release", "5.0.0")["qualifier"]
        # p2 compares these OSGi qualifiers as strings, so fixed width must match numeric order.
        qualifiers = [plan(f"v5.0.0-dev{n:03d}")["qualifier"] for n in range(1, 1000)]
        assert qualifiers == sorted(set(qualifiers))
        assert qualifiers[8:11] == ["dev009", "dev010", "dev011"]
        assert qualifiers[98:100] == ["dev099", "dev100"]
        assert "dev011" < "dev10" < "dev8" < qualifiers[900] < qualifiers[901]  # dev901, dev902
        print("PASS release policy: dev001–dev999, ordered qualifiers, retired tags and stable/RC rules")
    else:
        for key, value in plan(sys.argv[1], product_base()).items():
            print(f"{key}={str(value).lower() if isinstance(value, bool) else value}")
