"""Check what p2 will actually ship, not just the build's JDK version."""
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile


BUNDLES = {
    "org.tigris.subversion.clientadapter",
    "org.tigris.subversion.subclipse.core",
    "org.tigris.subversion.subclipse.ui",
    "org.tigris.subversion.subclipse.graph",
    "org.tigris.subversion.subclipse.mylyn",
    "com.collabnet.subversion.merge",
}
FEATURES = {
    "org.tigris.subversion.subclipse",
    "org.tigris.subversion.subclipse.graph.feature",
    "org.tigris.subversion.subclipse.mylyn.feature",
}


def check_bundle(jar, name):
    # Tycho 5 translates the PDE execution environment to an OSGi capability.
    manifest = jar.read("META-INF/MANIFEST.MF").decode().replace("\r\n ", "")
    if 'osgi.ee;filter:="(&(osgi.ee=JavaSE)(version=21))"' not in manifest:
        raise SystemExit(f"{name}: missing JavaSE-21")
    # Nested third-party JARs are not compiled by this build.
    classes = [path for path in jar.namelist() if path.endswith(".class")]
    if not classes:
        raise SystemExit(f"{name}: missing classes")
    for path in classes:
        with jar.open(path) as stream:
            if stream.read(8) != bytes.fromhex("CA FE BA BE 00 00 00 41"):
                raise SystemExit(f"{name}: {path} is not Java 21 (major 65, no preview)")
    print(f"{name}: {len(classes)} Java 21 classes")
    # Installation Details extracts about.html and its about_files/ directory.
    epl = "about_files/epl-v10.html"
    original = Path(__file__).resolve().parents[1] / "features/feature.subclipse/licenses/epl-v10.html"
    if (f'href="{epl}"'.encode() not in jar.read("about.html")
            or jar.namelist().count(epl) != 1 or jar.read(epl) != original.read_bytes()):
        raise SystemExit(f"{name}: missing or inconsistent offline EPL notice")
    for line in manifest.splitlines():
        if line.startswith("Bundle-SymbolicName:"):
            return line.split(":", 1)[1].partition(";")[0].strip()
    raise SystemExit(f"{name}: missing Bundle-SymbolicName")


def check_feature(jar, name):
    feature = ElementTree.fromstring(jar.read("feature.xml"))
    platform = feature.find("requires/import[@feature='org.eclipse.platform']")
    if (platform is None or platform.get("version") != "4.36.0"
            or platform.get("match") != "greaterOrEqual"):
        raise SystemExit(f"{name}: missing Eclipse Platform 4.36 requirement")
    return feature.get("id")


def verify():
    base = Path(__file__).resolve().parent
    site, = (base / "update-site/target").glob("*.zip")
    with ZipFile(site) as archive:
        for folder, expected, check in (("plugins", BUNDLES, check_bundle),
                                        ("features", FEATURES, check_feature)):
            found = set()
            for entry in archive.infolist():
                if not (entry.filename.startswith(folder + "/") and entry.filename.endswith(".jar")):
                    continue
                with ZipFile(BytesIO(archive.read(entry))) as jar:
                    identifier = check(jar, entry.filename)
                if identifier not in expected or identifier in found:
                    raise SystemExit(f"{entry.filename}: unexpected or duplicate {identifier!r}")
                found.add(identifier)
            if found != expected:
                raise SystemExit(f"{site}: missing {folder}: {sorted(expected - found)}")


if __name__ == "__main__":
    verify()
