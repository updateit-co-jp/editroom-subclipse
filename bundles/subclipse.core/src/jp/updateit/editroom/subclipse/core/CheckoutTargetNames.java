/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.core;

import java.util.Set;
import java.util.TreeSet;
import org.eclipse.core.resources.IProject;
import org.eclipse.osgi.util.NLS;
import jp.updateit.subclipse.core.Messages;
import jp.updateit.subclipse.core.SVNException;

/** Prevent a multi-project checkout from using the same effective project name twice. */
public final class CheckoutTargetNames {
  // Workspace filesystems can be case insensitive even on platforms where the default is not.
  private final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

  public void add(String name) throws SVNException {
    if (!names.add(name)) {
      throw new SVNException(NLS.bind(Messages.CheckoutCommand_duplicateProjectName, name));
    }
  }

  public static void validate(IProject[] projects) throws SVNException {
    CheckoutTargetNames names = new CheckoutTargetNames();
    for (IProject project : projects) {
      names.add(project.getName());
    }
  }
}
