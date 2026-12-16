/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package org.tigris.subversion.subclipse.core;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.tigris.subversion.subclipse.core.SVNTeamProviderType.AutoShareJob;

/** Standalone test with the built Core and Eclipse dependencies on the classpath. */
public final class AutoShareUpgradeTest {
  public static void main(String[] args) throws Exception {
    NullProgressMonitor monitor = new NullProgressMonitor();
    for (String message : new String[] {"Working copy busy", "", "Unknown error"}) {
      SVNException failure = new SVNException(message);
      try {
        AutoShareJob.confirmUpgrade(failure, monitor, AutoShareUpgradeTest::unexpected);
        throw new AssertionError("Ignored a status failure");
      } catch (SVNException reported) {
        if (reported != failure) throw new AssertionError("Lost the original failure");
      }
    }

    String text = "svn: " + SVNProviderPlugin.UPGRADE_NEEDED + " (test)";
    SVNException required = new SVNException(text);
    check(true, AutoShareJob.confirmUpgrade(required, monitor, () -> true));
    check(false, AutoShareJob.confirmUpgrade(required, monitor, () -> false));
    check(false, AutoShareJob.confirmUpgrade(
        new SVNException(text, true), monitor, AutoShareUpgradeTest::unexpected));
    check(false, AutoShareJob.confirmUpgrade(required, monitor, () -> {
      monitor.setCanceled(true);
      return true;
    }));
    check(false, AutoShareJob.confirmUpgrade(required, monitor, AutoShareUpgradeTest::unexpected));
    System.out.println("PASS: only an explicitly approved, non-cancelled upgrade can proceed");
  }

  private static boolean unexpected() {
    throw new AssertionError("Unexpected upgrade prompt");
  }

  private static void check(boolean expected, boolean actual) {
    if (expected != actual) throw new AssertionError("Unexpected working copy upgrade decision");
  }
}
