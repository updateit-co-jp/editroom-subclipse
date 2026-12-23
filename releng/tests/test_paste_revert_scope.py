# SPDX-License-Identifier: EPL-1.0
"""The automatic revert job must not refresh aliases outside its project rule."""
from pathlib import Path
import unittest

MANAGER = Path(__file__).resolve().parents[2] / (
    "bundles/subclipse.core/src/jp/updateit/subclipse/core/resourcesListeners/"
    "RevertResourceManager.java"
)


class PasteRevertScopeTest(unittest.TestCase):
    def test_job_refreshes_logical_target_after_restore(self):
        source = MANAGER.read_text()
        self.assertIn("MultiRule.combine(projectArray)", source)
        self.assertIn("endOperation(true, null, false)", source)
        self.assertNotIn(".endOperation();", source)
        self.assertIn(".refreshLocal(IResource.DEPTH_ZERO", source)
        self.assertLess(source.index("PastedFileRecovery.run("), source.index(".refreshLocal("))


if __name__ == "__main__":
    unittest.main()
