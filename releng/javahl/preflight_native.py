# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Check staged JavaHL DLLs/dylibs before packaging, without loading them."""

import argparse
import struct
from pathlib import Path

MAC_CPU = {"macosx-x86_64": 0x01000007, "macosx-aarch64": 0x0100000C}
WINDOWS = "win32-x86_64"
# OS dependencies assumed for the Windows candidate, not a list of allowed
# redistributions. Additional runtimes must not disappear on the build host's PATH.
WINDOWS_SYSTEM = {
    "advapi32.dll", "bcrypt.dll", "crypt32.dll", "kernel32.dll", "msvcrt.dll",
    "mswsock.dll", "ntdll.dll", "ole32.dll", "rpcrt4.dll", "secur32.dll",
    "shell32.dll", "shfolder.dll", "ucrtbase.dll", "user32.dll", "version.dll",
    "odbc32.dll", "wldap32.dll", "ws2_32.dll",
}
WINDOWS_REDISTRIBUTABLE = {"msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll"}


# System-provided Mach-O imports declared by the pinned 1.15.0 payloads. Apple
# may supply these via the dyld cache; do not require separate files on disk.
APPLE_SHARED_RUNTIME = {
    "/System/Library/Frameworks/CoreFoundation.framework/Versions/A/CoreFoundation",
    "/System/Library/Frameworks/CoreServices.framework/Versions/A/CoreServices",
    "/System/Library/Frameworks/Security.framework/Versions/A/Security",
    "/usr/lib/libSystem.B.dylib",
    "/usr/lib/libc++.1.dylib",
    "/usr/lib/libexpat.1.dylib",
    "/usr/lib/libiconv.2.dylib",
    "/usr/lib/libsasl2.2.dylib",
    "/usr/lib/libz.1.dylib",
}


def check_dll(data, names, *, reject_bundled_delay=False):
    # PE signature, COFF machine & DLL flag and PE32+ optional header.
    offset, = struct.unpack_from("<I", data, 0x3C)
    signature, cpu, count, size, flags, magic = struct.unpack_from("<4sHH12xHHH", data, offset)
    optional = offset + 24
    table = optional + size
    if (data[:2] != b"MZ" or signature != b"PE\0\0" or cpu != 0x8664
            or not flags & 0x2000 or magic != 0x20B
            or size < 112 or count > 96 or table + 40 * count > len(data)):
        raise ValueError("expected an x86_64 PE32+ DLL")

    # Import table addresses are relative to the loaded image. Only inspect
    # bytes present in the section's on-disk data, never zero-filled memory.
    sections = [struct.unpack_from("<III", data, table + 40 * i + 12) for i in range(count)]

    def locate(rva, length):
        for address, raw_size, start in sections:
            delta = rva - address
            if (rva and start and 0 <= delta and delta + length <= raw_size
                    and start + raw_size <= len(data)):
                return start + delta, start + raw_size
        raise ValueError("import reference outside DLL data")

    directories, = struct.unpack_from("<I", data, optional + 108)
    if 112 + directories * 8 > size:
        raise ValueError("truncated PE data directories")

    # IMAGE_IMPORT_DESCRIPTOR and ImgDelayDescr (RVA-based PE32+).
    eager = set()
    for index, stride, name_offset in ((1, 20, 12), (13, 32, 4)):
        if index >= directories:
            continue
        rva, length = struct.unpack_from("<II", data, optional + 112 + 8 * index)
        if not rva and not length:
            continue
        start, _ = locate(rva, length)
        for pos in range(start, start + length - stride + 1, stride):
            if not any(data[pos:pos + stride]):
                break
            if index == 13 and struct.unpack_from("<I", data, pos)[0] != 1:
                raise ValueError("expected RVA-based delay imports")
            name_rva, = struct.unpack_from("<I", data, pos + name_offset)
            begin, end = locate(name_rva, 1)
            nul = data.find(b"\0", begin, end)
            if nul <= begin:
                raise ValueError("missing or unterminated DLL name")
            name = data[begin:nul].decode("ascii").lower()
            if index == 1:
                eager.add(name)
            if not name.endswith(".dll") or any(c in name for c in "\\/:"):
                raise ValueError(f"unexpected DLL import name: {name}")
            if reject_bundled_delay and index == 13 and name in names:
                # The optional p2 loader only scopes dependency lookup to the
                # initial load. A bundled delay import could be resolved later.
                raise ValueError(f"unsupported delayed sibling: {name}")
            if (name not in names and name not in WINDOWS_SYSTEM
                    and name not in WINDOWS_REDISTRIBUTABLE
                    and not name.startswith(("api-ms-win-", "ext-ms-win-"))):
                kind = "delay-load" if index == 13 else "import"
                raise ValueError(f"missing {kind}: {name}")
        else:
            raise ValueError("unterminated DLL import table")
    return eager


def check_dylib(data, target, names, *, portable_imports=None):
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
            if portable_imports is not None and cmd != 0xD:
                # A candidate must not borrow an executable or global rpath.
                if cmd == 0x1C or path.startswith("@rpath/"):
                    raise ValueError(f"portable macOS candidate must use @loader_path, not {path}")
                if not path.startswith("@loader_path/") and path not in APPLE_SHARED_RUNTIME:
                    raise ValueError(f"unexpected non-bundled macOS dependency: {path}")
                if path.startswith("@loader_path/"):
                    portable_imports.add(path.removeprefix("@loader_path/"))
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


def verify(target, directory, *, reject_bundled_delay=False, portable_macos=False):
    paths = sorted(p for p in directory.iterdir()
                   if p.suffix.lower() in (".dll", ".dylib", ".jnilib", ".so"))
    names = {p.name for p in paths}
    win_names = {name.lower() for name in names} if target == WINDOWS else set()
    graph = {}
    for path in paths:
        try:
            if path.is_symlink() or not path.is_file():
                raise ValueError("stage real files, not links or directories")
            if target == WINDOWS and path.suffix.lower() == ".dll":
                check_dll(path.read_bytes(), win_names, reject_bundled_delay=reject_bundled_delay)
            elif target in MAC_CPU and path.suffix in (".dylib", ".jnilib"):
                data = path.read_bytes()
                references = set() if portable_macos else None
                identity = check_dylib(data, target, names, portable_imports=references)
                if portable_macos:
                    graph[path.name] = references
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
        if len(win_names) != len(names):
            raise ValueError("duplicate case-insensitive Windows DLL name")
        required = {"libsvnjavahl-1.dll", "libsvn_client-1.dll"}
        missing = required - win_names
        if missing:
            raise ValueError(f"missing: {', '.join(sorted(missing))}")
    else:
        if not names.intersection(("libsvnjavahl-1.dylib", "libsvnjavahl-1.jnilib")):
            raise ValueError("missing JavaHL JNI library")
        if not any(n.startswith("libsvn_client-1.") and n.endswith(".dylib") for n in names):
            raise ValueError("missing libsvn_client dylib")
        if portable_macos:
            # The expected payload is one closed graph beginning at the actual JNI.
            pending = ["libsvnjavahl-1.dylib"]
            if pending[0] not in graph:
                raise ValueError("missing portable macOS JavaHL JNI entry point")
            reachable = set()
            while pending:
                library = pending.pop()
                if library not in reachable:
                    reachable.add(library)
                    pending.extend(graph[library] - reachable)
            if len(reachable) != len(graph):
                raise ValueError("unused native libraries in portable macOS candidate: "
                                 + ", ".join(sorted(set(graph) - reachable)))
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
