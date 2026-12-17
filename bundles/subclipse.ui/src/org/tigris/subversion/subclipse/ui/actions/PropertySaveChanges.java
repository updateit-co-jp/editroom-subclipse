// SPDX-License-Identifier: EPL-1.0
package org.tigris.subversion.subclipse.ui.actions;

import java.util.HashSet;
import java.util.Set;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.runtime.IPath;

/** Tracks only the paths changed while SaveAsDialog is choosing an as-yet unknown destination. */
final class PropertySaveChanges implements IResourceChangeListener {
  // Do not retain an unbounded set of paths during a build or a large checkout.
  private static final int LIMIT = 4096;
  private final Set<IPath> changed = new HashSet<>();
  private boolean overflow;

  @Override
  public synchronized void resourceChanged(IResourceChangeEvent event) {
    record(event.getDelta());
  }

  private void record(IResourceDelta delta) {
    if (overflow || delta == null) return;
    if (delta.getKind() != IResourceDelta.CHANGED
        || (delta.getFlags() & (IResourceDelta.CONTENT | IResourceDelta.REPLACED | IResourceDelta.TYPE))
            != 0) {
      // A removed or replaced folder also invalidates all paths beneath it.
      changed.add(delta.getFullPath());
      overflow = changed.size() > LIMIT;
      return;
    }
    for (IResourceDelta child : delta.getAffectedChildren()) {
      if (overflow) break;
      record(child);
    }
  }

  synchronized boolean mayHaveChanged(IPath destination) {
    if (overflow) return true;
    for (IPath path : changed) {
      if (path.isPrefixOf(destination)) return true;
    }
    return false;
  }
}
