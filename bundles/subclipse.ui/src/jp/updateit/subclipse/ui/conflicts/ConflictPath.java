/**
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at http://www.eclipse.org/legal/epl-v10.html
 */
package jp.updateit.subclipse.ui.conflicts;

import org.eclipse.core.runtime.IPath;

/** Display a JavaHL conflict that cannot be mapped to an Eclipse resource. */
public final class ConflictPath {
  private ConflictPath() {}

  public static String forDisplay(IPath workspace, IPath path) {
    // The location is the actual target, even when its name ends in ".tmp".
    if (workspace != null && workspace.isPrefixOf(path)
        && workspace.segmentCount() < path.segmentCount()) {
      return path.makeRelativeTo(workspace).toOSString();
    }
    return path.toOSString();
  }
}
