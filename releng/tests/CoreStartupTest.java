/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package startup;

import org.eclipse.core.runtime.Platform;
import org.eclipse.equinox.app.IApplication;
import org.eclipse.equinox.app.IApplicationContext;
import org.osgi.framework.Bundle;

/** Only run against the disposable p2 install in verify-platform.sh. */
public final class CoreStartupTest implements IApplication {
  @Override
  public Object start(IApplicationContext context) throws Exception {
    Bundle core = Platform.getBundle("org.tigris.subversion.subclipse.core");
    Bundle ui = Platform.getBundle("org.tigris.subversion.subclipse.ui");
    if (core == null || ui == null || core.getState() == Bundle.ACTIVE
        || ui.getState() == Bundle.ACTIVE) {
      throw new AssertionError("Expected installed, not-yet-active Core and UI bundles");
    }

    // Loading a UI message handler here would recreate one side of the
    // Core/UI activation deadlock, without having to race two startup jobs.
    core.start(Bundle.START_TRANSIENT);
    if (core.getState() != Bundle.ACTIVE || ui.getState() == Bundle.ACTIVE) {
      throw new AssertionError("Starting Core must not start the SVN UI bundle");
    }
    System.out.println("PASS: Subclipse Core activated without starting the UI bundle");
    return IApplication.EXIT_OK;
  }

  @Override
  public void stop() {}
}
