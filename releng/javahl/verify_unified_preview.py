# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Check the published p2 identities, category, filters and physical artifact hashes."""
from argparse import ArgumentParser
from hashlib import sha256, sha512
from io import BytesIO
from lzma import decompress
from pathlib import Path, PurePosixPath
from xml.etree import ElementTree as ET
from zipfile import ZipFile

from stage_native import NOTICES

CORE = "jp.updateit.subclipse"
CORE_GROUP = f"{CORE}.feature.group"
PRODUCT = f"{CORE}.install.feature.group"
OPTIONAL_JAVAHL = f"{CORE}.javahl.optional.feature.group"
ECLIPSE_REPO = "https://download.eclipse.org/releases/2025-06/202506111000/"
HOST = f"{CORE}.javahl"
GROUPS = {f"{HOST}.{os}.feature.group": tuple(
    f"{HOST}.{os}.{arch}" for arch in arches)
    for os, arches in (("linux", ("x86_64",)), ("win32", ("x86_64",)),
                       ("macosx", ("aarch64", "x86_64")))}
FRAGMENTS = {fragment for family in GROUPS.values() for fragment in family}
PRODUCT_PARTS = {CORE_GROUP, *(f"{CORE}.{x}.feature.feature.group" for x in ("graph", "mylyn"))}
JNA = "com.sun.jna"


def check(condition, detail):
    if not condition:
        raise ValueError(detail)


def filters(node):
    return "".join((node.findtext("filter") or "").split())


def target(os, ws, arch):
    return f"(&(osgi.arch={arch})(osgi.os={os})(osgi.ws={ws}))"


def checksums(read, entry, host):
    with ZipFile(BytesIO(read(entry))) as jar:
        members = jar.namelist()
        check(len(members) == len(set(members)) and jar.testzip() is None,
              f"{entry}: duplicate ZIP member or CRC mismatch")
        for name in NOTICES:
            path = f"native/{name}"
            check(path in members and jar.read(path).strip(),
                  f"{entry}: missing or empty bundled {path}")
        sums = {}
        for line in jar.read("native/SHA256SUMS").decode("ascii").splitlines():
            digest, name = line.split("  ", 1)
            check(name not in sums, f"duplicate {name} in {entry}")
            sums[name] = digest
        covered = {name for name in members
                   if name.startswith("native/") and not name.endswith(("/", "/SHA256SUMS"))}
        covered |= set(host)
        check(set(sums) == covered, f"{entry}: unexpected or missing checksum coverage")
        for name, digest in sums.items():
            body = host[name] if name in host else jar.read(name)
            check(sha256(body).hexdigest() == digest, f"{entry} stale digest: {name}")


def check_artifact_properties(artifact, key, data):
    properties = artifact.findall("properties/property")
    props = {p.attrib["name"]: p.attrib["value"] for p in properties}
    check(len(props) == len(properties), f"{key}: duplicate artifact property")
    for name in ("artifact.size", "download.size"):
        check(props.get(name) == str(len(data)), f"{key}: {name} metadata mismatch")
    check(props.get("download.checksum.sha-256") == sha256(data).hexdigest(),
          f"{key}: SHA-256 metadata mismatch")
    if "download.checksum.sha-512" in props:
        check(props["download.checksum.sha-512"] == sha512(data).hexdigest(),
              f"{key}: SHA-512 metadata mismatch")


def verify(path):
    with ZipFile(path) as zip:
        files = zip.namelist()
        check(len(files) == len(set(files)) and zip.testzip() is None, "duplicate ZIP member or CRC mismatch")

        def metadata(kind):
            with ZipFile(BytesIO(zip.read(f"{kind}.jar"))) as index:
                xml = index.read(f"{kind}.xml")
            for other, decode in ((f"{kind}.xml", lambda b: b), (f"{kind}.xml.xz", decompress)):
                if other in files:
                    check(ET.canonicalize(decode(zip.read(other))) == ET.canonicalize(xml),
                          f"{other} metadata differs from {kind}.jar")
            return ET.fromstring(xml)

        units = {}
        for unit in metadata("content").findall("units/unit"):
            identifier = unit.attrib["id"]
            check(identifier not in units, f"more than one IU or version for {identifier}")
            units[identifier] = unit
        required_roots = {PRODUCT, OPTIONAL_JAVAHL}
        for identifier, display in ((PRODUCT, "editroom-subclipse"),
                                    (OPTIONAL_JAVAHL, "editroom-subclipse JavaHL (Optional)")):
            props = units[identifier].findall("properties/property[@name='org.eclipse.equinox.p2.name']")
            check([p.get("value") for p in props] == [display],
                  f"{identifier}: expected visible product name {display}")
        group_property = "org.eclipse.equinox.p2.type.group"
        flat_visible = {name for name, unit in units.items()
                        if unit.find(f"properties/property[@name='{group_property}'][@value='true']") is not None}
        check(flat_visible == required_roots, f"unexpected selectable groups in flat view: {flat_visible}")
        categories = [u for u in units.values()
                      if u.find("properties/property[@name='org.eclipse.equinox.p2.type.category']") is not None]
        check(len(categories) == 1, "expected exactly one visible category")
        category = categories[0]
        check(category.find("properties/property[@name='org.eclipse.equinox.p2.name']").get("value")
              == "Subclipse", "expected the Subclipse install category")
        entries = {r.attrib["name"]: r for r in category.findall("requires/required")}
        check(set(entries) == required_roots,
              f"category options: missing {sorted(required_roots - set(entries))}, "
              f"unexpected {sorted(set(entries) - required_roots)}; "
              f"available groups {sorted(identifier for identifier in units if identifier.endswith('.feature.group'))}")

        def requirements(identifier):
            return {r.attrib["name"]: r for r in units[identifier].findall("requires/required")}

        root_requirements = requirements(PRODUCT)
        check(PRODUCT_PARTS <= set(root_requirements),
              f"{PRODUCT} must install Core, Revision Graph and Mylyn")
        for name in PRODUCT_PARTS:
            dep = root_requirements[name]
            check(dep.get("optional") != "true" and dep.get("min", "1") != "0" and not filters(dep),
                  f"{name} must be mandatory, not platform-filtered")
        check(not any(name.startswith(HOST) for name in root_requirements),
              "the product must not mandate bundled JavaHL")
        jhl_requirements = requirements(OPTIONAL_JAVAHL)
        parent = jhl_requirements.get(PRODUCT)
        check(parent is not None and not filters(parent) and parent.get("optional") != "true" and
              parent.get("min", "1") != "0",
              f"selecting JavaHL alone must also select the product; actual options: "
              f"{[(name, dep.attrib, filters(dep)) for name, dep in jhl_requirements.items()]}")
        check(set(jhl_requirements) & GROUPS.keys() == set(GROUPS), "missing platform choice")
        check(HOST not in jhl_requirements and not filters(units[OPTIONAL_JAVAHL]),
              "no bundled host dependency on unsupported platforms")
        check(not filters(entries[PRODUCT]) and not filters(entries[OPTIONAL_JAVAHL]),
              "only the two portable choices should be listed in Subclipse")
        refs = {r.get("uri") or r.get("location") for r in metadata("content").findall("references/repository")}
        check(ECLIPSE_REPO.rstrip("/") in {u.rstrip("/") for u in refs if u},
              f"missing official Eclipse dependency repository: {refs}")

        mode = {
            f"{HOST}.linux.feature.group": target("linux", "gtk", "x86_64"),
            f"{HOST}.win32.feature.group": target("win32", "win32", "x86_64"),
            f"{HOST}.macosx.feature.group":
                "(&(osgi.os=macosx)(osgi.ws=cocoa)(|(osgi.arch=aarch64)(osgi.arch=x86_64)))",
        }
        fragment_filters = {
            f"{HOST}.linux.x86_64": mode[f"{HOST}.linux.feature.group"],
            f"{HOST}.win32.x86_64": mode[f"{HOST}.win32.feature.group"],
            f"{HOST}.macosx.aarch64": target("macosx", "cocoa", "aarch64"),
            f"{HOST}.macosx.x86_64": target("macosx", "cocoa", "x86_64"),
        }
        check(HOST in units and not filters(units[HOST]), "one common JavaHL host must be present")
        for identifier in (CORE_GROUP, CORE, f"{CORE}.core", f"{CORE}.ui", f"{CORE}.merge"):
            if identifier in units:
                check(not any(r.get("name", "").startswith(HOST) for r in units[identifier].findall("requires/required")),
                      f"{identifier} must not enable JavaHL automatically")
        for root, fragments in GROUPS.items():
            unit = units[root]
            check(filters(unit) == mode[root], f"{root}: platform group filter")
            check(filters(jhl_requirements[root]) == mode[root],
                  f"{root}: platform dependency filter {filters(jhl_requirements[root])}, expected {mode[root]}")
            requirements = {q.get("name"): q for q in unit.findall("requires/required")}
            check(CORE_GROUP in requirements and HOST in requirements, f"{root}: missing required core or host")
            check((set(requirements) & FRAGMENTS) == set(fragments), f"{root}: unexpected fragment dependency")
            check((JNA in requirements) == (root == f"{HOST}.win32.feature.group"), f"{root}: incorrectly scoped JNA")
            for fragment in fragments:
                check(filters(requirements[fragment]) == fragment_filters[fragment] == filters(units[fragment]),
                      f"{root}: incorrect dependency/fragment platform filter for {fragment}")
            print(root, filters(unit))

        payloads = {}
        for artifact in metadata("artifacts").findall("artifacts/artifact"):
            classifier, identifier, version = (artifact.get(k) for k in ("classifier", "id", "version"))
            key = classifier, identifier, version
            check(key not in payloads, f"duplicate p2 ArtifactKey {key}")
            directory = {"osgi.bundle": "plugins", "org.eclipse.update.feature": "features"}[classifier]
            filename = f"{directory}/{identifier}_{version}.jar"
            check_artifact_properties(artifact, key, zip.read(filename))
            payloads[key] = filename
        jar_paths = {x for x in files if PurePosixPath(x).parent.name in {"plugins", "features"} and x.endswith(".jar")}
        check(jar_paths == set(payloads.values()), "site must not contain unindexed feature/bundle JARs")
        host_jar, = (v for (c, i, _), v in payloads.items() if c == "osgi.bundle" and i == HOST)
        with ZipFile(BytesIO(zip.read(host_jar))) as jar:
            host = {name: jar.read(name) for name in ("lib/svn-javahl.jar", "lib/adapter-javahl.jar")}
        for fragment in FRAGMENTS:
            fragment_jar, = (v for (c, i, _), v in payloads.items() if c == "osgi.bundle" and i == fragment)
            checksums(zip.read, fragment_jar, host)

    print("PASS two selectable roots, mandatory Graph/Mylyn, three filtered JavaHL paths and a single host")


def check_staged(archive):
    # Reuse the platform verifiers: unpacked About notices, exact staged bytes,
    # architecture/linker closure, host shape and platform-specific dependencies.
    from stage_macos import JNI as mac_jni, check as mac_check
    from stage_windows import JNI as win_jni
    from verify_native_site import verify_site
    from verify_windows_site import check_runtime

    root = Path(__file__).resolve().parents[2]
    verify_site(root, archive, platform="win32", ws="win32", arches=("x86_64",),
                group_filter=target("win32", "win32", "x86_64"), jni=win_jni, check=check_runtime,
                extra=(JNA,), allowed_native_ids=FRAGMENTS)
    verify_site(root, archive, platform="macosx", ws="cocoa", arches=("aarch64", "x86_64"),
                group_filter="(&(osgi.os=macosx)(osgi.ws=cocoa)(|(osgi.arch=aarch64)(osgi.arch=x86_64)))",
                jni=mac_jni, check=mac_check, allowed_native_ids=FRAGMENTS)


if __name__ == "__main__":
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("archive")
    cli.add_argument("--staged", action="store_true")
    args = cli.parse_args()
    verify(args.archive)
    if args.staged:
        check_staged(args.archive)
