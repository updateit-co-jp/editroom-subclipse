/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */
package startup;

import java.nio.file.Files;
import java.util.Arrays;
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
    String[] args = (String[]) context.getArguments().get(IApplicationContext.APPLICATION_ARGS);
    if (Arrays.asList(args).contains("--svnkit")) {
      Bundle adapter = Platform.getBundle("org.tigris.subversion.clientadapter.svnkit");
      Bundle svnkit = Platform.getBundle("org.tmatesoft.svnkit");
      if (adapter == null || svnkit == null) {
        throw new AssertionError("Offline installation did not provision SVNKit");
      }
      adapter.start(Bundle.START_TRANSIENT);
      Class<?> factory = svnkit.loadClass("org.tmatesoft.svn.core.io.SVNRepositoryFactory");
      var repository = Files.createTempDirectory("svnkit-repository").resolve("repository").toFile();
      factory.getMethod("createLocalRepository", java.io.File.class, boolean.class, boolean.class)
          .invoke(null, repository, false, false);
      if (!repository.isDirectory()) {
        throw new AssertionError("SVNKit did not create a local repository");
      }
      System.out.println("PASS: SVNKit adapter activated and created a local repository");
    }
    return IApplication.EXIT_OK;
  }

  @Override
  public void stop() {}
}
