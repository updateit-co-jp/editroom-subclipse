# SPDX-License-Identifier: EPL-1.0
# Copyright (c) 2026 udi-subclipse contributors.
"""Exercise the naming rule against a disposable Git repository."""
import importlib.util
from pathlib import Path
import subprocess
import tempfile
import unittest

CHECKER = Path(__file__).resolve().parents[1] / "check-java-packages.py"
SPEC = importlib.util.spec_from_file_location("java_packages", CHECKER)
policy = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(policy)


class PackageChangeTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.git("init", "-q", "-b", "trunk")
        self.git("config", "user.name", "Fixture")
        self.git("config", "user.email", "fixture@example.com")
        self.write("legacy/Original.java", "package jp.updateit.subclipse.core;\nclass Original {}\n")
        self.write("adapter/Adapter.java", "package org.tigris.adapter;\nclass Adapter {}\n")
        self.write("OldDefault.java", "class OldDefault {}\n")
        self.git("commit", "-qm", "baseline")

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.root), *args], text=True)

    def write(self, name, content):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        self.git("add", "--", name)

    def verify(self):
        return policy.violations(self.root, "trunk")

    def test_new_editroom_package_and_existing_legacy_package_pass(self):
        self.write("new source/New.java", "package jp.updateit.editroom.subclipse.newcode;\nclass New {}\n")
        self.write("legacy/Another.java", "package jp.updateit.subclipse.core;\nclass Another {}\n")
        self.write("adapter/Adapter.java", "package org.tigris.adapter;\nclass Adapter { int x; }\n")
        self.assertEqual(self.verify(), ([], 3))

    def test_new_unowned_or_legacy_package_fails_even_with_comments(self):
        self.write("new source/Bad.java", "/*\npackage jp.updateit.editroom.subclipse;\n*/\n"
                   "package jp.updateit.subclipse.oldextension;\nclass Bad {}\n")
        self.write("Another.java", "package jp.updateit.editroom.subclipsefake;\nclass Another {}\n")
        self.assertEqual(len(self.verify()[0]), 2)

    def test_unnamed_source_is_grandfathered_only_for_existing_file(self):
        self.write("OldDefault.java", "class OldDefault { int x; }\n")
        self.write("NewDefault.java", "class NewDefault {}\n")
        problems, count = self.verify()
        self.assertEqual(count, 2)
        self.assertEqual(len(problems), 1)
        self.assertIn("NewDefault.java", problems[0])

    def test_java_template_and_module_declaration(self):
        self.write("fixture/Bad.java.in", "package org.unknown.example;\n")
        self.write("module-info.java", "module newmodule {}\n")
        errors, count = self.verify()
        self.assertEqual(count, 1)
        self.assertIn("fixture/Bad.java.in", errors[0])

    def test_base_branch_is_not_assumed_to_be_named_master(self):
        self.git("switch", "-qc", "feature")
        self.write("New.java", "package jp.updateit.editroom.subclipse;\nclass New {}\n")
        self.git("commit", "-qm", "feature")
        self.assertEqual(self.verify(), ([], 1))


if __name__ == "__main__":
    unittest.main()
