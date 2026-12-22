# SPDX-License-Identifier: EPL-1.0
"""Keep the Synchronize view's revert scope bound to its confirmed items."""
from pathlib import Path
import unittest

SUBSCRIBER = Path(__file__).resolve().parents[2] / (
    "bundles/subclipse.ui/src/jp/updateit/subclipse/ui/subscriber"
)


class SyncRevertSelectionTest(unittest.TestCase):
    def test_revert_uses_only_dialog_targets_and_never_recursive_view_roots(self):
        action = (SUBSCRIBER / "RevertSynchronizeAction.java").read_text()
        operation = (SUBSCRIBER / "RevertSynchronizeOperation.java").read_text()
        self.assertNotIn("setSelectedResources(", action)
        self.assertIn("resourcesToRevert = revertPage.getSelectedResources()", operation)
        self.assertEqual(operation.count("new RevertOperation("), 1)
        self.assertIn("new RevertOperation(getPart(), resourcesToRevert)", operation)
        self.assertNotIn("setRecurse(true)", operation)
        self.assertIn("setApproval(revertPage.takeApproval())", operation)


if __name__ == "__main__":
    unittest.main()
