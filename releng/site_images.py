#!/usr/bin/env python3
# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Inventory images in a built p2 site. This is not a redistribution decision."""
import argparse
from collections import Counter
import csv
from hashlib import sha1, sha256
from html.parser import HTMLParser
from io import BytesIO
from pathlib import Path, PurePosixPath
import subprocess
import sys
from zipfile import BadZipFile, ZipFile

import composite_icons
import product_icon

ROOT = Path(__file__).resolve().parents[1]
UPSTREAM = "776381af0ad1174e5db82f052194c71a7fb0cce4"
REPLACEMENT = "f0605016b297a62c599103f6179617f88b1a46e5"
LUCIDE = "f12b0de177fbc2a6795e99be065887e72b237123"
SILK = "938d23be9bb8a0867daccb18186f5901cb58aaf6"
SUBVERSIVE = "38c65976047c86e73885cf307cd747e6251701ca"
SUBVERSIVE_NOTICES = {
    "about_files/subversive/ATTRIBUTION.html":
        "7a7b7f50fb218e2b5f11db84d56da4d152cb803fdd11f82cf716bb6f464a7228",
    "about_files/subversive/UPSTREAM-ABOUT.html":
        "5c7b159cd7df2e2d9e77fc102bea47365cbd3354c87b08476714be6a1b44e9ee",
    "about_files/epl-v10.html":
        "4fd64aeed340d62a64a8da4b371efe0f6d0d745f4d2dbefacba86c646d36bc72",
}
# This is the notice shipped by historical Subclipse (UPSTREAM), not the
# byte content of the separate readme in the author's GitHub repository.
GRAPH_SILK_NOTICE = "about_files/silk/readme.txt"
GRAPH_SILK_NOTICE_SHA256 = "9677f88fb496c6c0af26606e0855c5159bb128ec4a47edb60298a6c91b0c9e0b"
SILK_FILES = {"bundles/subclipse.graph/icons/chart_organisation.png": "chart_organisation.png",
              "bundles/subclipse.merge/icons/checkmark.png": "tick.png"}
IMAGES = {".png", ".gif", ".svg", ".jpeg", ".jpg", ".bmp", ".ico", ".webp", ".tif", ".tiff"}
PRODUCT_PLUGIN_DIRS = {"plugins", "subclipse/eclipse/plugins"}
HEADER = ("archive", "entry", "sha256", "source", "origin", "change", "terms", "evidence", "status")


def blob(data):
    # Compare to existing Git object names, not to a filename or file count.
    return sha1(b"blob %d\0" % len(data) + data, usedforsecurity=False).hexdigest()


def tree(revision):
    listing = subprocess.check_output(
        ["git", "ls-tree", "-rz", revision, "--", "bundles", "releng/icon-source"], cwd=ROOT)
    files = {}
    for entry in listing.decode().split("\0"):
        if entry:
            info, path = entry.split("\t", 1)
            files[path] = info.split()[-1]
    return files


def symbolic_name(data):
    fields = data.decode().replace("\r\n", "\n").replace("\n ", "").splitlines()
    return next((line.partition(":")[2].partition(";")[0].strip() for line in fields
                 if line.startswith("Bundle-SymbolicName:")), None)


class AboutEvidence(HTMLParser):
    def __init__(self):
        super().__init__()
        self.hrefs = set()
        self.text = []
        self.ignored = []

    def handle_starttag(self, tag, attrs):
        if tag in {"head", "script", "style", "template"}:
            self.ignored.append(tag)
        elif not self.ignored and tag == "a":
            self.hrefs.add(dict(attrs).get("href"))

    def handle_endtag(self, tag):
        if self.ignored and self.ignored[-1] == tag:
            self.ignored.pop()

    def handle_data(self, data):
        if not self.ignored:
            self.text.append(data)


def about_evidence(about):
    evidence = AboutEvidence()
    evidence.feed(about.decode("utf-8", errors="replace"))
    evidence.close()
    return evidence


def notice_links(about):
    return about_evidence(about).hrefs


def classify(jar, path, data, source, original, replacement):
    name = PurePosixPath(path)
    if path in product_icon.ICONS:
        svg = source / product_icon.SOURCE
        ok = svg.is_file() and product_icon.render(svg.read_bytes(), product_icon.ICONS[path]) == data
        return (product_icon.SOURCE, "rendered from SVG", "EPL 1.0, update it, Inc.", product_icon.SOURCE,
                "matched" if ok else "source-gap")

    about = jar.read("about.html") if "about.html" in jar.namelist() else b""
    composite = composite_icons.source_of(path)
    if composite and (source / composite).is_file():
        svg = (source / composite).read_bytes()
        used = composite_icons.lucide_names(svg)
        origin = f"{composite}; Lucide {LUCIDE}: {', '.join(used)}" if used else composite
        files = [composite_icons.NOTICE] + ["about_files/lucide/" + f for f in ("LICENSE.lucide", "LICENSE.feather")]
        expected = [composite_icons.attribution(source, path.split("/")[1])]
        expected += [(source / "bundles" / path.split("/")[1] / f).read_bytes() for f in files[1:]
                     if (source / "bundles" / path.split("/")[1] / f).is_file()]
        links, names = notice_links(about), jar.namelist()
        status = "matched"
        if not composite_icons.matches(data, svg):
            status = "source-gap"
        elif len(expected) != len(files) or not all(
                f in names and f in links and jar.read(f) == e for f, e in zip(files, expected)):
            status = "notice-gap"
        return (origin, "composed and recolored" if used else "drawn for this fork",
                "ISC + Feather MIT; EPL 1.0, update it, Inc." if used else "EPL 1.0, update it, Inc.",
                ";".join([composite, *files]), status)
    if name.parent.name == "lucide" and blob(data) == replacement.get(path):
        svg = "releng/icon-source/lucide/" + name.with_suffix(".svg").name
        origin = f"https://github.com/lucide-icons/lucide/blob/{LUCIDE}/icons/{name.stem}.svg"
        files = ["ATTRIBUTION.txt", "LICENSE.lucide", "LICENSE.feather"]
        folder = "about_files/lucide/"
        links = notice_links(about)
        old_folder = path.split("/", 2)[2].rsplit("/", 1)[0] + "/"
        # Older releases linked the notices in the icon directory itself.
        if not any(folder + f in links for f in files) and any(old_folder + f in links for f in files):
            folder = old_folder
        evidence = [folder + f for f in files]
        names = jar.namelist()
        status = "notice-gap"
        if not (source / svg).is_file() or blob((source / svg).read_bytes()) != replacement.get(svg):
            status = "source-gap"
        elif all(f in names and f in links and
                 blob(jar.read(f)) == replacement.get(str(name.parent / PurePosixPath(f).name))
                 for f in evidence) and origin.encode() in jar.read(evidence[0]):
            status = "matched"
        return origin, "16px PNG, recolored", "ISC + Feather MIT", ";".join(evidence), status

    if blob(data) != original.get(path):
        return "-", "unknown", "unconfirmed", "-", "unclassified"

    if path in SILK_FILES:
        origin = f"https://github.com/markjames/famfamfam-silk-icons/blob/{SILK}/icons/{SILK_FILES[path]}"
        credit = about_evidence(about)
        body = " ".join("".join(credit.text).split())
        ok = ("Mark James" in body and name.name in body and origin in credit.hrefs
              and "https://creativecommons.org/licenses/by/2.5/" in credit.hrefs)
        evidence = "about.html"
        if path == "bundles/subclipse.graph/icons/chart_organisation.png":
            evidence += ";" + GRAPH_SILK_NOTICE
            ok = (ok and GRAPH_SILK_NOTICE in credit.hrefs
                  and GRAPH_SILK_NOTICE in jar.namelist()
                  and sha256(jar.read(GRAPH_SILK_NOTICE)).hexdigest() == GRAPH_SILK_NOTICE_SHA256)
        return origin, "unchanged", "CC BY 2.5", evidence, "matched" if ok else "notice-gap"

    if name.parent.name == "subversive":
        table = "about_files/subversive/ATTRIBUTION.html"
        ok = (table in notice_links(about)
              and all(f in jar.namelist() and sha256(jar.read(f)).hexdigest() == expected
                      for f, expected in SUBVERSIVE_NOTICES.items())
              and sha256(data).hexdigest().encode() in jar.read(table))
        origin = ("https://eclipse.googlesource.com/subversive/subversive/+/"
                  f"{SUBVERSIVE}/org.eclipse.team.svn.ui/icons/")
        return (origin, "unchanged", "EPL 1.0 per upstream notice; see exceptions",
                ";".join(SUBVERSIVE_NOTICES),
                "matched" if ok else "notice-gap")

    origin = f"https://github.com/subclipse/subclipse/blob/{UPSTREAM}/{path}"
    return (origin, "unchanged since upstream", "individual permission/exception unconfirmed",
            "about.html (bundle only)" if about else "-", "needs-review")


def inventory(site, source, original, replacement):
    modules = {}
    for manifest in source.glob("bundles/*/META-INF/MANIFEST.MF"):
        identifier = symbolic_name(manifest.read_bytes())
        if not identifier or identifier in modules:
            raise ValueError(f"missing or duplicate bundle ID: {manifest}")
        modules[identifier] = manifest.parents[1].relative_to(source).as_posix()

    retired = {v for k, v in original.items() if "/full/tortoise/" in k
               or k == "bundles/subclipse.merge/icons/merge_aborted.gif"}

    def visit(jar, location, module=None):
        names = jar.namelist()
        if len(set(names)) != len(names):
            raise ValueError(f"duplicate ZIP entries: {location}")
        for entry in sorted(names):
            name = PurePosixPath(entry)
            if name.suffix.lower() in {".jar", ".zip"}:
                with ZipFile(BytesIO(jar.read(entry))) as inner:
                    bundle = None
                    # p2 sites and the official Dropins archive use different
                    # roots. Do not attribute nested/third-party JARs to our source tree.
                    if (not location and name.suffix.lower() == ".jar"
                            and name.parent.as_posix() in PRODUCT_PLUGIN_DIRS
                            and "META-INF/MANIFEST.MF" in inner.namelist()):
                        bundle = modules.get(symbolic_name(inner.read("META-INF/MANIFEST.MF")))
                    yield from visit(inner, f"{location}!{entry}" if location else entry, bundle)
            elif name.suffix.lower() in IMAGES:
                data = jar.read(entry)
                local = module and not name.is_absolute() and ".." not in name.parts
                path = f"{module}/{entry}" if local else "-"
                if blob(data) in retired:
                    details = ("retired in #13", "matches retired bytes", "see #7", "-", "retired")
                elif path == "-" or not (source / path).is_file() or (source / path).read_bytes() != data:
                    details = ("-", "no exact source match", "unconfirmed", "-", "source-gap")
                else:
                    details = classify(jar, path, data, source, original, replacement)
                yield (location or "(site)", entry, sha256(data).hexdigest(), path, *details)

    with ZipFile(site) as package:
        rows = list(visit(package, ""))
    if not rows:
        raise ValueError("no images found in site")
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("zip", type=Path)
    parser.add_argument("--source", type=Path, default=ROOT, help="corresponding source root")
    args = parser.parse_args()
    try:
        rows = inventory(args.zip, args.source, tree(UPSTREAM), tree(REPLACEMENT))
    except subprocess.CalledProcessError:
        sys.exit(f"Git history required: {UPSTREAM} and {REPLACEMENT}")
    except (OSError, BadZipFile, ValueError) as error:
        sys.exit(str(error))
    writer = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    writer.writerow(HEADER)
    writer.writerows(rows)
    statuses = Counter(row[-1] for row in rows)
    print(f"{len(rows)} paths; {len({row[2] for row in rows})} distinct images; {dict(statuses)}",
          file=sys.stderr)
    if statuses.keys() - {"matched", "needs-review", "notice-gap"}:
        return 1
    return 2 if statuses.keys() != {"matched"} else 0


if __name__ == "__main__":
    sys.exit(main())
