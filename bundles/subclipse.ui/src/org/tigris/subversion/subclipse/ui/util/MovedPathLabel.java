/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.util;

import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;

/** Shared display convention for an SVN move in the selection tree and property page. */
public final class MovedPathLabel {
  private MovedPathLabel() {}

  public static String forDisplay(String absolutePath) {
    return forDisplay(
        ResourcesPlugin.getWorkspace().getRoot().getLocation(), IPath.fromOSString(absolutePath));
  }

  static String forDisplay(IPath workspace, IPath moved) {
    if (workspace != null
        && workspace.isPrefixOf(moved)
        && moved.segmentCount() > workspace.segmentCount()) {
      // Keep the leading slash used for workspace children in both views.
      return "/" + moved.makeRelativeTo(workspace).toString(); // $NON-NLS-1$
    }
    return moved.toOSString();
  }
}
