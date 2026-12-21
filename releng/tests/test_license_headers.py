# Copyright (c) 2026 udi-subclipse contributors.
# SPDX-License-Identifier: EPL-1.0

import os
from pathlib import Path
import runpy
import tempfile
import unittest
from unittest.mock import patch

MODULE = runpy.run_path(str(Path(__file__).resolve().parents[1] / "license-headers.py"))
DESIRED = MODULE["desired"]


class LicenseHeadersTest(unittest.TestCase):
    def operation(self, current, *, upstream=None, prior=None, suffix="java"):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / ("Input." + suffix)
            path.write_bytes(current.encode("utf-8"))
            with patch.dict(DESIRED.__globals__,
                            {"original_text": lambda ref, *_: upstream if ref == "upstream" else prior}):
                result = DESIRED(os.fspath(path), "upstream", {}, 2026, "prior")
            self.assertEqual(path.read_bytes(), current.encode("utf-8"))
            return result

    def test_preserves_fork_contributors_and_spdx(self):
        header = "// Copyright (c) 2026 udi-subclipse contributors.\n// SPDX-License-Identifier: EPL-1.0"
        source = header + "\nclass Test {}\n"
        self.assertEqual(self.operation(source, prior=source), (None, None))

    def test_reports_missing_or_altered_notice_without_replacing_it(self):
        base = "/* Copyright (c) 2020 Upstream. */\nclass Test {}\n"
        source = "/* Copyright (c) 2026 Third Party Contributors. */\nclass Test2 {}\n"
        for upstream, prior in ((base, None), (None, base)):
            change, problem = self.operation(source, upstream=upstream, prior=prior)
            self.assertIsNone(change)
            self.assertIsNotNone(problem)

    def test_preserves_foreign_license_on_modified_code(self):
        header = "/* Copyright (c) 2020 Vendor. Licensed under the Apache License 2.0. */"
        source = header + "\nclass Test2 {}\n"
        self.assertEqual(self.operation(source, upstream=header + "\nclass Test {}\n"), (None, None))

    def test_adds_only_our_modification_preserving_original_bytes(self):
        header = "/* Copyright (c) 2020 Upstream. SPDX-License-Identifier: EPL-1.0 */"
        before = header + '\nclass Test { String v = "a b"; }\n'
        after = header + '\nclass Test { String v = "a  b"; }\n'
        change, problem = self.operation(after, upstream=before)
        self.assertIsNone(problem)
        self.assertIn(header, change)
        self.assertIn("Modifications Copyright (c) 2026 update it, Inc.", change)
        self.assertIn('String v = "a  b";', change)
        self.assertEqual(self.operation(change, upstream=before), (None, None))

    def test_keeps_shebang_and_crlf(self):
        before = "#!/usr/bin/env python3\r\nprint('ok')\r\n"
        change, problem = self.operation(before, suffix="py")
        self.assertIsNone(problem)
        self.assertTrue(change.startswith("#!/usr/bin/env python3\r\n"))
        self.assertEqual(change.replace("\r\n", "").count("\n"), 0)


if __name__ == "__main__":
    unittest.main()
