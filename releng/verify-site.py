"""Check what p2 will actually ship, not just the build's JDK version."""
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile


def check_bundle(jar, name):
    check_lucide_notices(jar, name)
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


def check_feature(jar, name):
    feature = ElementTree.fromstring(jar.read("feature.xml"))
    platform = feature.find("requires/import[@feature='org.eclipse.platform']")
    if (platform is None or platform.get("version") != "4.36.0"
            or platform.get("match") != "greaterOrEqual"):
        raise SystemExit(f"{name}: missing Eclipse Platform 4.36 requirement")


def verify():
    base = Path(__file__).resolve().parent
    site, = (base / "update-site/target").glob("*.zip")
    with ZipFile(site) as archive:
        for folder, count, check in (("plugins", 7, check_bundle), ("features", 4, check_feature)):
            jars = [n for n in archive.namelist() if n.startswith(folder + "/") and n.endswith(".jar")]
            if len(jars) != count:
                raise SystemExit(f"{site}: expected {count} {folder}, got {jars}")
            for name in jars:
                with ZipFile(BytesIO(archive.read(name))) as jar:
                    check(jar, name)


def check_lucide_notices(jar, name):
    if name.startswith("plugins/org.tigris.subversion.subclipse.ui_"):
        icons = "icons/full/lucide/"
    elif name.startswith(("plugins/org.tigris.subversion.subclipse.graph_",
                          "plugins/com.collabnet.subversion.merge_")):
        icons = "icons/lucide/"
    else:
        return
    about = jar.read("about.html")
    for notice in ("ATTRIBUTION.txt", "LICENSE.lucide", "LICENSE.feather"):
        source = icons + notice
        local = "about_files/lucide/" + notice
        if (jar.namelist().count(source) != 1 or jar.namelist().count(local) != 1
                or f'href="{local}"'.encode() not in about
                or not jar.read(source).strip() or jar.read(local) != jar.read(source)):
            raise SystemExit(f"{name}: missing or inconsistent Lucide notice: {notice}")


if __name__ == "__main__":
    verify()
