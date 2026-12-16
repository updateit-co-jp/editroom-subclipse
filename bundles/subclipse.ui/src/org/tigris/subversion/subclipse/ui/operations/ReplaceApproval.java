/*******************************************************************************
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v1.0 which accompanies this distribution,
 * and is available at https://www.eclipse.org/legal/epl-v10.html
 *******************************************************************************/
package org.tigris.subversion.subclipse.ui.operations;

import java.util.HashMap;
import java.util.Map;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.resources.LocalResourceStatus;
import org.tigris.subversion.subclipse.core.resources.SVNWorkspaceRoot;
import org.tigris.subversion.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

/** State of the selected resources before the user confirms the overwrite, not at job start. */
public final class ReplaceApproval {
  private final Map<IResource, Long> stamps = new HashMap<>();
  private final Map<IFolder, Map<IResource, Long>> folders = new HashMap<>();

  public ReplaceApproval(IResource[] resources) {
    for (IResource resource : resources) stamps.put(resource, resource.getModificationStamp());
  }

  /** Only the action has an overwrite prompt. Do not access the file system on the UI thread. */
  public void capture(boolean removeUnversioned, IProgressMonitor monitor)
      throws CoreException, InterruptedException {
    for (IResource resource : stamps.keySet()) {
      if (monitor.isCanceled()) throw new InterruptedException();
      if (removeUnversioned && resource instanceof IFolder folder && folder.isAccessible()) {
        LocalResourceStatus status = SVNWorkspaceRoot.peekResourceStatusFor(folder);
        if (status != null && SVNStatusKind.UNVERSIONED.equals(status.getTextStatus()))
          folders.put(folder, children(folder, monitor));
      }
    }
    if (monitor.isCanceled()) throw new InterruptedException();
  }

  boolean matches(IResource resource) {
    Long stamp = stamps.get(resource);
    return stamp != null && stamp == resource.getModificationStamp();
  }

  boolean matchesDeletion(IResource resource, IProgressMonitor monitor)
      throws CoreException, InterruptedException {
    if (resource instanceof IFolder folder) {
      // A folder's own stamp does not reflect changes to its descendants. Direct callers
      // without a preview cannot authorize the recursive deletion of a non-empty folder.
      Map<IResource, Long> expected = folders.getOrDefault(folder, Map.of());
      if (!expected.equals(children(folder, monitor))
          || !folder.isSynchronized(IResource.DEPTH_INFINITE)) return false;
    }
    return matches(resource);
  }

  private static Map<IResource, Long> children(IFolder folder, IProgressMonitor monitor)
      throws CoreException, InterruptedException {
    Map<IResource, Long> children = new HashMap<>();
    try {
      folder.accept(
          (IResource child) -> {
            if (monitor.isCanceled()) throw new OperationCanceledException();
            if (child.isLinked(IResource.CHECK_ANCESTORS)) throw changed();
            if (!folder.equals(child)) children.put(child, child.getModificationStamp());
            return true;
          },
          IResource.DEPTH_INFINITE,
          IContainer.INCLUDE_HIDDEN | IContainer.INCLUDE_TEAM_PRIVATE_MEMBERS);
    } catch (OperationCanceledException e) {
      throw new InterruptedException();
    }
    return children;
  }

  private static SVNException changed() {
    return new SVNException(Policy.bind("ReplaceOperation.changed")); //$NON-NLS-1$
  }
}
