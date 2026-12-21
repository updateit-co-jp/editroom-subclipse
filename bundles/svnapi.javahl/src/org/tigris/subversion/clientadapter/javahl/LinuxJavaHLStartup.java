/*
 * Copyright (c) 2026 udi-subclipse contributors.
 * SPDX-License-Identifier: EPL-1.0
 */

package org.tigris.subversion.clientadapter.javahl;

import org.eclipse.ui.IStartup;

/** Runs after the workbench initializes, on Eclipse's background startup thread. */
public final class LinuxJavaHLStartup implements IStartup {
  @Override
  public void earlyStartup() {
    BundledJavaHL.checkDependenciesAtStartup();
  }
}
