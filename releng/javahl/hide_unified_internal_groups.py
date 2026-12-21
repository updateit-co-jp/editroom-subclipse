# SPDX-License-Identifier: EPL-1.0

"""Expose just the two public choices in Eclipse's ungrouped p2 view."""

import argparse
from copy import copy
from io import BytesIO
from lzma import compress, decompress
from pathlib import Path
from tempfile import TemporaryDirectory
from xml.dom import minidom
from zipfile import ZipFile

from verify_unified_preview import GROUPS, PRODUCT_PARTS

GROUP_PROPERTY = "org.eclipse.equinox.p2.type.group"
INTERNAL = PRODUCT_PARTS | set(GROUPS)


def hide(xml):
    doc = minidom.parseString(xml)
    [units] = doc.documentElement.getElementsByTagName("units")
    seen = set()
    for unit in units.getElementsByTagName("unit"):
        name = unit.getAttribute("id")
        if name not in INTERNAL:
            continue
        if name in seen:
            raise ValueError(f"duplicate dependency-only feature {name}")
        seen.add(name)
        [properties] = unit.getElementsByTagName("properties")
        [flag] = (p for p in properties.getElementsByTagName("property")
                  if p.getAttribute("name") == GROUP_PROPERTY)
        if flag.getAttribute("value") not in {"true", "false"}:
            raise ValueError(f"{name}: unexpected p2 group visibility flag")
        # Keep the IU, capability, dependencies, filter, version and artifacts;
        # only the UI's 'available group' predicate must stop matching it.
        flag.setAttribute("value", "false")
    if seen != INTERNAL:
        raise ValueError(f"missing dependency-only features: {INTERNAL - seen}")
    return doc.toxml(encoding="UTF-8")


def rewrite(archive):
    with TemporaryDirectory(dir=archive.resolve().parent) as work:
        result = Path(work) / archive.name
        with ZipFile(archive) as source, ZipFile(result, "w") as target:
            names = source.namelist()
            if len(names) != len(set(names)):
                raise ValueError("duplicate ZIP member")
            with ZipFile(BytesIO(source.read("content.jar"))) as old, BytesIO() as buffer:
                # Never rewrite any signed metadata or existing release asset.
                if old.namelist() != ["content.xml"]:
                    raise ValueError("expected fresh unsigned content.jar containing only content.xml")
                xml = old.read("content.xml")
                updated = hide(xml)
                with ZipFile(buffer, "w") as jar:
                    jar.writestr(copy(old.getinfo("content.xml")), updated)
                content = buffer.getvalue()
            target.comment = source.comment
            for info in source.infolist():
                data = source.read(info)
                if info.filename == "content.jar":
                    data = content
                elif info.filename == "content.xml":
                    if data != xml:
                        raise ValueError("plain p2 metadata differs from content.jar")
                    data = updated
                elif info.filename == "content.xml.xz":
                    if decompress(data) != xml:
                        raise ValueError("XZ p2 metadata differs from content.jar")
                    data = compress(updated)
                target.writestr(copy(info), data)
        result.replace(archive)
    print("PASS hidden dependency-only feature groups; all p2 dependencies and JARs retained")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("archive", type=Path)
    rewrite(cli.parse_args().archive)
