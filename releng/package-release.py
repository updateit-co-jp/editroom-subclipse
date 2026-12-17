"""Prepare the downloadable Eclipse archives and their SHA-256 files."""

import argparse
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import re
from shutil import copyfile
from urllib.request import urlopen
from xml.etree import ElementTree
from zipfile import ZIP_DEFLATED, ZipFile

ROOT = Path(__file__).resolve().parent.parent
CORE = "org.tigris.subversion.subclipse"
SVNKIT_FEATURE = "org.tigris.subversion.clientadapter.svnkit.feature"
SVNKIT_BUNDLES = {"org.tmatesoft.svnkit", "org.tmatesoft.sqljet", "com.trilead.ssh2"}
SQLJET_MAVEN = "https://repo.maven.apache.org/maven2/org/tmatesoft/sqljet/sqljet/1.1.10"
SQLJET_SOURCES = {
    "sqljet-1.1.10-sources.jar": "968216bb5d4e0707a594f77dab81e5004fbf0d0b508c5f14a997f333baae9a3f",
    "sqljet-1.1.10.pom": "3bf8ce0a915582bf39e7b575a38605f2be94638236c97340ee11982f2226b3d7",
}


def repository_zip(module):
    site, = (ROOT / "releng" / module / "target").glob("*.zip")
    return site


def jar_entries(site, folder):
    return {
        Path(entry).name.split("_", 1)[0]: entry
        for entry in site.namelist()
        if entry.startswith(folder + "/") and entry.endswith(".jar")
    }


def included_plugins(site, entry):
    with ZipFile(BytesIO(site.read(entry))) as jar:
        feature = ElementTree.fromstring(jar.read("feature.xml"))
    return {plugin.attrib["id"] for plugin in feature.findall("plugin")}


def package_release(version, output):
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", version):
        raise ValueError(f"Invalid archive version: {version}")

    update_site = repository_zip("update-site")
    offline_site = repository_zip("offline-site")
    update = output / f"subclipse-update-site-{version}.zip"
    dropins = output / f"subclipse-dropins-{version}.zip"
    offline = output / f"subclipse-offline-svnkit-{version}.zip"

    with ZipFile(update_site) as site, ZipFile(offline_site) as offline_repo:
        features = jar_entries(site, "features")
        plugins = jar_entries(site, "plugins")
        core_feature = features[CORE]
        core_plugins = included_plugins(site, core_feature)
        offline_features = jar_entries(offline_repo, "features")
        offline_plugins = jar_entries(offline_repo, "plugins")
        expected_plugins = core_plugins | SVNKIT_BUNDLES | included_plugins(
            site, features[SVNKIT_FEATURE]
        )
        if set(offline_features) != {CORE, SVNKIT_FEATURE} or set(offline_plugins) != expected_plugins:
            raise ValueError(f"Unexpected offline repository contents: {list(offline_features)}, "
                             f"{list(offline_plugins)}")

        output.mkdir(parents=True, exist_ok=True)
        with ZipFile(dropins, "w", compression=ZIP_DEFLATED) as archive:
            for entry in [core_feature, *(plugins[bundle] for bundle in sorted(core_plugins))]:
                archive.writestr("subclipse/eclipse/" + entry, site.read(entry))
            archive.write(ROOT / "LICENSE.md", "subclipse/LICENSE.md")

    copyfile(update_site, update)
    copyfile(offline_site, offline)
    with ZipFile(offline, "a", compression=ZIP_DEFLATED) as archive:
        archive.write(ROOT / "LICENSE.md", "LICENSE.md")
        archive.write(ROOT / "releng/offline-site/SOURCES.txt", "SOURCES.txt")
        for name, expected_digest in SQLJET_SOURCES.items():
            with urlopen(f"{SQLJET_MAVEN}/{name}", timeout=30) as response:
                data = response.read()
            if sha256(data).hexdigest() != expected_digest:
                raise ValueError(f"Unexpected SHA-256 for {name}")
            archive.writestr(f"sources/{name}", data)
    for archive in (update, dropins, offline):
        with archive.open("rb") as data:
            digest = sha256(data.read()).hexdigest()
        archive.with_suffix(".zip.sha256").write_text(
            f"{digest}  {archive.name}\n", encoding="ascii"
        )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version", help="Release tag or build identifier")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    package_release(args.version, args.output)
