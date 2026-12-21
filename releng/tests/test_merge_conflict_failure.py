# SPDX-License-Identifier: EPL-1.0
"""Check that graphical conflict error reporting cannot gate the JavaHL callback."""
from pathlib import Path
import unittest

RESOLVER = Path(__file__).resolve().parents[2] / (
    "bundles/subclipse.merge/src/com/collabnet/subversion/merge/SVNConflictResolver.java"
)


class GraphicalConflictFailureTest(unittest.TestCase):
    def test_failed_resolution_remains_pending_without_waiting_for_error_dialog(self):
        source = RESOLVER.read_text()
        self.assertNotIn("while (wait)", source)
        failure = source.split("catch (RuntimeException failure)", 1)[1]
        handler, report = failure.split("private void reportConflictFailure", 1)
        self.assertIn("Choice.postpone", handler)
        self.assertIn("applyToAllTextResolution = null;", handler)
        self.assertIn("return conflictResolution;", handler)
        report = report.split("private File createTempFile", 1)[0]
        self.assertIn("display.asyncExec", report)
        self.assertIn("SWT.ERROR_DEVICE_DISPOSED", report)


if __name__ == "__main__":
    unittest.main()
