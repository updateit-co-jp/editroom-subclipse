"""Check staged JavaHL DLLs/dylibs before packaging, without loading them."""

import argparse
import struct
from pathlib import Path

MAC_CPU = {"macosx-x86_64": 0x01000007, "macosx-aarch64": 0x0100000C}
WINDOWS = "win32-x86_64"


def check_dll(data):
    # PE signature, COFF machine & DLL flag and PE32+ optional header.
    offset, = struct.unpack_from("<I", data, 0x3C)
    signature, cpu, size, flags, magic = struct.unpack_from("<4sH14xHHH", data, offset)
    if (data[:2] != b"MZ" or signature != b"PE\0\0" or cpu != 0x8664
            or not flags & 0x2000 or magic != 0x20B
            or size < 112 or offset + 24 + size > len(data)):
        raise ValueError("expected an x86_64 PE32+ DLL")


def check_dylib(data, target, names):
    # One CPU per fragment. Walk only the Mach-O load commands, not strings
    # embedded in debug info. Darwin's LC_REQ_DYLD is a flag, not a command.
    magic, cpu, _, kind, count, size = struct.unpack_from("<6I", data)
    if magic != 0xFEEDFACF or cpu != MAC_CPU[target] or kind != 6:
        raise ValueError(f"expected a thin {target} Mach-O dylib")
    pos, end = 32, 32 + size
    if not count or end > len(data):
        raise ValueError("missing or truncated Mach-O load commands")
    install_name = None
    has_rpath = needs_rpath = False
    for _ in range(count):
        cmd, length = struct.unpack_from("<II", data, pos)
        cmd &= 0x7FFFFFFF
        if length < 8 or length % 8 or pos + length > end:
            raise ValueError("invalid Mach-O command size")
        # LOAD_DYLIB, ID_DYLIB, LOAD_WEAK_DYLIB, REEXPORT_DYLIB,
        # LAZY_LOAD_DYLIB, LOAD_UPWARD_DYLIB and RPATH.
        if cmd in (0xC, 0xD, 0x18, 0x1F, 0x20, 0x23, 0x1C):
            offset, = struct.unpack_from("<I", data, pos + 8)
            if offset < (12 if cmd == 0x1C else 24) or offset >= length:
                raise ValueError("invalid Mach-O path offset")
            name, nul, _ = data[pos + offset:pos + length].partition(b"\0")
            if not name or not nul:
                raise ValueError("invalid Mach-O path")
            path = name.decode("utf-8")
            if cmd == 0xD:
                if install_name is not None:
                    raise ValueError("duplicate LC_ID_DYLIB")
                install_name = path
            elif path.startswith("@rpath/"):
                needs_rpath = True
            if cmd == 0x1C:
                has_rpath = True
                if path not in ("@loader_path", "@loader_path/"):
                    raise ValueError(f"unexpected LC_RPATH: {path}")
            elif (cmd != 0xD and path.startswith(("/usr/lib/", "/System/Library/"))
                  and ".." not in path.split("/")):
                pass
            elif not path.startswith(("@loader_path/", "@rpath/")):
                raise ValueError(f"non-relocatable install name: {path}")
            elif path.split("/", 1)[1] not in names:
                raise ValueError(f"missing sibling: {path}")
        pos += length
    if not install_name:
        raise ValueError("missing LC_ID_DYLIB")
    if needs_rpath and not has_rpath:
        raise ValueError("missing LC_RPATH @loader_path")
    if pos != end:
        raise ValueError("inconsistent Mach-O command count")
    return install_name.split("/", 1)[1]


def verify(target, directory):
    paths = sorted(p for p in directory.iterdir()
                   if p.suffix.lower() in (".dll", ".dylib", ".jnilib", ".so"))
    names = {p.name for p in paths}
    for path in paths:
        try:
            if path.is_symlink() or not path.is_file():
                raise ValueError("stage real files, not links or directories")
            if target == WINDOWS and path.suffix.lower() == ".dll":
                check_dll(path.read_bytes())
            elif target in MAC_CPU and path.suffix in (".dylib", ".jnilib"):
                data = path.read_bytes()
                identity = check_dylib(data, target, names)
                if identity != path.name:
                    # Allow a versioned file and its unversioned regular-file alias,
                    # but not a distinct library accidentally given the same identity.
                    sibling = directory / identity
                    if sibling.is_symlink() or not sibling.is_file() or sibling.read_bytes() != data:
                        raise ValueError(f"LC_ID_DYLIB identifies a different staged library: {identity}")
            else:
                raise ValueError(f"unexpected library for {target}")
        except (ValueError, struct.error) as e:
            raise ValueError(f"{path.name}: {e}") from e
    if target == WINDOWS:
        if len({n.lower() for n in names}) != len(names):
            raise ValueError("duplicate case-insensitive Windows DLL name")
        required = {"libsvnjavahl-1.dll", "libsvn_client-1.dll"}
        missing = required - {n.lower() for n in names}
        if missing:
            raise ValueError(f"missing: {', '.join(sorted(missing))}")
    else:
        if not names.intersection(("libsvnjavahl-1.dylib", "libsvnjavahl-1.jnilib")):
            raise ValueError("missing JavaHL JNI library")
        if not any(n.startswith("libsvn_client-1.") and n.endswith(".dylib") for n in names):
            raise ValueError("missing libsvn_client dylib")
    return len(paths)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=[WINDOWS, *MAC_CPU])
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    try:
        count = verify(args.target, args.directory)
    except (ValueError, OSError) as error:
        parser.exit(1, f"{args.target}: {error}\n")
    print(f"{args.target}: checked headers of {count} files (not a runtime test)")
