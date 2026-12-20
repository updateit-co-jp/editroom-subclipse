"""Check the Windows JavaHL p2 site and the staged DLLs without loading them."""
from pathlib import Path

from preflight_native import WINDOWS_REDISTRIBUTABLE, check_dll
from stage_windows import ARCH, JNI, check
from verify_native_site import one, verify_site


def check_runtime(arch, native):
    check(arch, native)
    # Runtime advice assumes these DLLs are direct eager JNI dependencies.
    # Refuse a changed PE dependency set until its diagnostics are reviewed.
    imports = check_dll((native / JNI).read_bytes(), {p.name.lower() for p in native.iterdir()})
    if imports & WINDOWS_REDISTRIBUTABLE != WINDOWS_REDISTRIBUTABLE:
        raise ValueError("unexpected VC++ imports in the pinned Windows JNI")


def verify(root, archive):
    verify_site(root, archive, platform="win32", ws="win32", arches=(ARCH,), jni=JNI, check=check_runtime,
                group_filter="(&(osgi.arch=x86_64)(osgi.os=win32)(osgi.ws=win32))",
                extra=("com.sun.jna",))


if __name__ == "__main__":
    base = Path(__file__).resolve().parents[2]
    site = one((base / "releng/javahl-windows-site/target").glob("*.zip"), "Windows site")
    verify(base, site)
