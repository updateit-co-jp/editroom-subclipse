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
