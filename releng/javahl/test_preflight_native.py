# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Synthetic header tests only. No native code is loaded."""

import struct
import tempfile
import unittest
from pathlib import Path

from preflight_native import verify


def dll(cpu=0x8664):
    buf = bytearray(512)
    buf[:2] = b"MZ"
    struct.pack_into("<I", buf, 0x3C, 128)
    struct.pack_into("<4sH14xHHH", buf, 128, b"PE\0\0", cpu, 240, 0x2000, 0x20B)
    return buf


def imports(regular="", delayed=""):
    """One data section holding synthetic descriptors only, no executable code."""
    buf = dll() + bytearray(512)
    struct.pack_into("<H", buf, 128 + 6, 1)
    struct.pack_into("<I", buf, 152 + 108, 16)
    struct.pack_into("<III", buf, 152 + 240 + 12, 0x1000, 512, 512)
    for kind, value, start, size, name_at in (
            (1, regular, 0, 20, 12), (13, delayed, 128, 32, 4)):
        if not value:
            continue
        struct.pack_into("<II", buf, 152 + 112 + kind * 8, 0x1000 + start, 2 * size)
        struct.pack_into("<I", buf, 512 + start, 1)
        struct.pack_into("<I", buf, 512 + start + name_at, 0x1000 + start + 80)
        buf[512 + start + 80:512 + start + 80 + len(value)] = value.encode("ascii")
    return buf


def dylib(cpu, commands):
    body = bytearray()
    for kind, name in commands:
        data = name.encode() + b"\0"
        length = (24 + len(data) + 7) & ~7
        body += struct.pack("<III12x", kind, length, 24) + data.ljust(length - 24, b"\0")
    return struct.pack("<8I", 0xFEEDFACF, cpu, 0, 6, len(commands), len(body), 0, 0) + body


class PreflightTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)

    def test_windows(self):
        (self.folder / "libsvnjavahl-1.dll").write_bytes(dll())
        with self.assertRaisesRegex(ValueError, "missing: libsvn_client"):
            verify("win32-x86_64", self.folder)
        (self.folder / "libsvn_client-1.dll").write_bytes(dll())
        self.assertEqual(verify("win32-x86_64", self.folder), 2)
        for data in (dll(0x14C), dll(0xAA64), b"MZ", dll()[:160]):
            (self.folder / "libapr-1.dll").write_bytes(data)
            with self.assertRaisesRegex(ValueError, "libapr-1.dll"):
                verify("win32-x86_64", self.folder)

    def test_windows_checks_imports_of_every_sibling(self):
        (self.folder / "libsvnjavahl-1.dll").write_bytes(imports("LIBSVN_CLIENT-1.DLL"))
        (self.folder / "libsvn_client-1.dll").write_bytes(imports("libapr-1.dll", "serf.dll"))
        with self.assertRaisesRegex(ValueError, "libsvn_client-1.dll: missing import: libapr-1.dll"):
            verify("win32-x86_64", self.folder)
        (self.folder / "LiBaPr-1.DLL").write_bytes(imports("Kernel32.DLL"))
        with self.assertRaisesRegex(ValueError, "libsvn_client-1.dll: missing delay-load: serf.dll"):
            verify("win32-x86_64", self.folder)
        (self.folder / "serf.dll").write_bytes(imports("api-ms-win-core-file-l1-1-0.dll"))
        self.assertEqual(verify("win32-x86_64", self.folder), 4)

    def test_windows_scoped_loader_rejects_delayed_siblings_only(self):
        (self.folder / "libsvnjavahl-1.dll").write_bytes(imports("libsvn_client-1.dll"))
        client = self.folder / "libsvn_client-1.dll"
        (self.folder / "libapr-1.dll").write_bytes(dll())
        client.write_bytes(imports("kernel32.dll", "LiBaPr-1.DLL"))
        self.assertEqual(verify("win32-x86_64", self.folder), 3)
        with self.assertRaisesRegex(ValueError, "unsupported delayed sibling: libapr-1.dll"):
            verify("win32-x86_64", self.folder, reject_bundled_delay=True)
        client.write_bytes(imports("libapr-1.dll", "kernel32.dll"))
        self.assertEqual(verify("win32-x86_64", self.folder, reject_bundled_delay=True), 3)

    def test_windows_import_bounds(self):
        (self.folder / "libsvn_client-1.dll").write_bytes(dll())
        jni = self.folder / "libsvnjavahl-1.dll"
        for field, value, message in (
                (152 + 108, 17, "truncated PE data"),
                (152 + 112 + 8, 0x1200, "outside DLL data"),
                (152 + 112 + 12, 20, "unterminated DLL import table"),
                (512 + 12, 0x1201, "outside DLL data"),
                (512 + 128, 0, "expected RVA-based delay imports")):
            with self.subTest(field=field):
                buf = imports("kernel32.dll", "shell32.dll")
                struct.pack_into("<I", buf, field, value)
                jni.write_bytes(buf)
                with self.assertRaisesRegex(ValueError, message):
                    verify("win32-x86_64", self.folder)
        jni.write_bytes(imports("folder/dependency.dll"))
        with self.assertRaisesRegex(ValueError, "unexpected DLL import name"):
            verify("win32-x86_64", self.folder)

    def test_mac(self):
        client = "libsvn_client-1.0.dylib"
        jni = "libsvnjavahl-1.dylib"
        jni_id = (0xD, "@rpath/" + jni)
        for target, cpu in (("macosx-x86_64", 0x01000007), ("macosx-aarch64", 0x0100000C)):
            (self.folder / client).write_bytes(dylib(cpu, [
                (0xD, "@rpath/" + client), (0xC, "/usr/lib/libSystem.B.dylib")]))
            for extra in ([(0xC, "@loader_path/" + client)],
                          [(0x8000001C, "@loader_path"), (0xC, "@rpath/" + client)]):
                (self.folder / jni).write_bytes(dylib(cpu, [jni_id, *extra]))
                self.assertEqual(verify(target, self.folder), 2)
            for ref, error in (("/opt/local/lib/" + client, "non-relocatable"),
                               ("@loader_path/missing.dylib", "missing sibling"),
                               ("@rpath/" + client, "missing LC_RPATH")):
                (self.folder / jni).write_bytes(dylib(cpu, [jni_id, (0xC, ref)]))
                with self.assertRaisesRegex(ValueError, error):
                    verify(target, self.folder)
            for data in (b"bad", dylib(cpu, [jni_id])[:-1], dylib(0x123, [jni_id])):
                (self.folder / jni).write_bytes(data)
                with self.assertRaisesRegex(ValueError, jni):
                    verify(target, self.folder)

    def test_mac_portable_dependency_closure(self):
        jni = self.folder / "libsvnjavahl-1.dylib"
        client = self.folder / "libsvn_client-1.0.dylib"
        apr = self.folder / "libapr-1.0.dylib"
        for target, cpu in (("macosx-x86_64", 0x01000007), ("macosx-aarch64", 0x0100000C)):
            with self.subTest(target=target):
                def make(path, *deps):
                    path.write_bytes(dylib(cpu, [(0xD, "@loader_path/" + path.name), *deps]))
                make(jni, (0xC, "@loader_path/" + client.name))
                make(client, (0xC, "@loader_path/" + apr.name))
                apr.unlink(missing_ok=True)
                with self.assertRaisesRegex(ValueError, "missing sibling"):
                    verify(target, self.folder, portable_macos=True)
                make(apr, (0xC, "/usr/lib/libSystem.B.dylib"))
                self.assertEqual(verify(target, self.folder, portable_macos=True), 3)
                for external in ("/opt/homebrew/opt/apr/lib/libapr-1.0.dylib", "/usr/lib/libnot-reviewed.dylib"):
                    make(apr, (0xC, external))
                    with self.assertRaisesRegex(ValueError, "non-bundled macOS dependency"):
                        verify(target, self.folder, portable_macos=True)
                make(apr, (0xC, "/usr/lib/libSystem.B.dylib"))
                make(client, (0x8000001C, "@loader_path"), (0xC, "@rpath/" + apr.name))
                with self.assertRaisesRegex(ValueError, "must use @loader_path"):
                    verify(target, self.folder, portable_macos=True)

    def test_mac_install_name_identifies_the_staged_library(self):
        for target, cpu in (("macosx-x86_64", 0x01000007), ("macosx-aarch64", 0x0100000C)):
            with self.subTest(target=target):
                client = self.folder / "libsvn_client-1.0.dylib"
                jni = self.folder / "libsvnjavahl-1.dylib"
                install = (0xD, "@rpath/" + client.name)
                client.write_bytes(dylib(cpu, [install]))
                # A second real file may be a byte-identical alias for a versioned library.
                alias = self.folder / "libsvn_client-1.dylib"
                alias.write_bytes(client.read_bytes())
                jni_id = (0xD, "@rpath/" + jni.name)
                link = (0xC, "@loader_path/" + client.name)
                jni.write_bytes(dylib(cpu, [jni_id, link]))
                self.assertEqual(verify(target, self.folder), 3)
                jni.write_bytes(dylib(cpu, [install, link]))
                with self.assertRaisesRegex(ValueError, "different staged library"):
                    verify(target, self.folder)
                jni.write_bytes(dylib(cpu, [jni_id, jni_id, link]))
                with self.assertRaisesRegex(ValueError, "duplicate LC_ID_DYLIB"):
                    verify(target, self.folder)


if __name__ == "__main__":
    unittest.main()
