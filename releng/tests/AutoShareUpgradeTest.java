/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.core;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.NullProgressMonitor;
import jp.updateit.subclipse.core.SVNTeamProviderType.AutoShareJob;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;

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
    for (boolean beforeStart : new boolean[] {true, false}) {
      skippedWhileQueued(beforeStart, false);
      skippedWhileQueued(beforeStart, true);
    }
    System.out.println("PASS: upgrade decisions and cleanup of skipped auto-share requests");
  }

  private static void skippedWhileQueued(
      boolean beforeStart, boolean anotherProvider) {
    AtomicBoolean accessible = new AtomicBoolean(anotherProvider);
    IProject project =
        (IProject)
            Proxy.newProxyInstance(
                IProject.class.getClassLoader(),
                new Class<?>[] {IProject.class},
                (proxy, method, args) -> {
                  switch (method.getName()) {
                    case "isAccessible":
                      return accessible.get();
                    case "getSessionProperty":
                      return null;
                    case "getPersistentProperty":
                      return "example.otherProvider";
                    case "hashCode":
                      return System.identityHashCode(proxy);
                    case "equals":
                      return proxy == args[0];
                    default:
                      throw new AssertionError("Unexpected project access: " + method);
                  }
                });
    AutoShareJob job = new AutoShareJob();
    // Simulate share() without scheduling an asynchronous job in a real workspace.
    SVNWorkspaceRoot.setManagedBySubclipse(project);
    job.projectsToShare.add(project);
    try {
      if (beforeStart) {
        if (job.shouldRun()) throw new AssertionError("Ineligible project remained queued");
      } else {
        job.run(new NullProgressMonitor());
      }
      // Check just the provisional marker without resolving providers in a real workspace.
      accessible.set(false);
      if (!job.isQueueEmpty() || SVNWorkspaceRoot.isManagedBySubclipse(project)) {
        throw new AssertionError("Skipped project left marked as managed");
      }
    } finally {
      SVNWorkspaceRoot.unsetManagedBySubclipse(project);
    }
  }

  private static boolean unexpected() {
    throw new AssertionError("Unexpected upgrade prompt");
  }

  private static void check(boolean expected, boolean actual) {
    if (expected != actual) throw new AssertionError("Unexpected working copy upgrade decision");
  }
}
