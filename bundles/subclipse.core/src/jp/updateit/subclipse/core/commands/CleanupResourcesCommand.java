/**
 * ***************************************************************************** Copyright (c) 2005,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */

/**
 * Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.core.commands;

import java.util.LinkedHashSet;
import java.util.Set;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.client.OperationManager;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;

/**
 * Remove stale transactions and locks from the working copy. This operation can only be run on
 * folders.
 */
public class CleanupResourcesCommand implements ISVNCommand {

  private final SVNWorkspaceRoot root;
  private final IResource[] resources;

  public CleanupResourcesCommand(SVNWorkspaceRoot root, IResource[] resources) {
    this.root = root;
    this.resources = resources;
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.commands.ISVNCommand#run(org.eclipse.core.runtime.IProgressMonitor)
   */
  public void run(IProgressMonitor monitor) throws SVNException {
    ISVNClientAdapter svnClient = null;
    OperationManager operation = OperationManager.getInstance();
    boolean started = false;
    Set<IResource> cleanedUpResources = new LinkedHashSet<>();
    try {
      monitor.beginTask(null, 100 * resources.length);
      checkCanceled(monitor);
      svnClient = root.getRepository().getSVNClient();
      operation.beginOperation(svnClient);
      started = true;
      for (IResource resource : resources) {
        checkCanceled(monitor);
        if (resource.getLocation() != null) {
          // Do not forcibly interrupt JavaHL while it processes the working-copy queue.
          // Cancellation takes effect before the next selected target.
          svnClient.cleanup(resource.getLocation().toFile());
          cleanedUpResources.add(resource);
        }
        monitor.worked(100);
      }
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } finally {
      try {
        if (started) {
          Set<IResource> refreshResources = new LinkedHashSet<>();
          try {
            for (IResource resource : cleanedUpResources) {
              addToRefreshList(refreshResources, resource);
            }
          } finally {
            operation.endOperation(true, refreshResources);
          }
        }
      } finally {
        try {
          if (svnClient != null) root.getRepository().returnSVNClient(svnClient);
        } finally {
          monitor.done();
        }
      }
    }
  }

  private static void checkCanceled(IProgressMonitor monitor) throws SVNException {
    if (monitor.isCanceled()) {
      throw new SVNException(SVNClientException.OPERATION_INTERRUPTED, true);
    }
  }

  private void addToRefreshList(Set<IResource> refreshResources, IResource resource) {
    refreshResources.add(resource);
    OperationManager.getInstance().onNotify(resource.getLocation().toFile(), null);
    if (resource instanceof IContainer) {
      try {
        IResource[] children = ((IContainer) resource).members();
        for (IResource child : children) {
          if (child instanceof IContainer && child.getLocation() != null) {
            addToRefreshList(refreshResources, child);
          }
        }
      } catch (CoreException e) {
      }
    }
  }
}
