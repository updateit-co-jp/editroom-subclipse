/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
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
