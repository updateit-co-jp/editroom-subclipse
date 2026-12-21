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

import java.io.File;
import java.text.Collator;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.Status;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.client.OperationManager;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.core.util.Util;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNNodeKind;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import org.tigris.subversion.svnclientadapter.utils.SVNStatusUtils;

/**
 * Revert changes made to the local verion of a file. This is equivalent to replace with base
 * revision
 */
public class RevertResourcesCommand implements ISVNCommand {

  private final SVNWorkspaceRoot root;
  private final IResource[] resources;
  private IResource[] resourcesToRevert;
  private boolean recurse = false;
  private IProject project;
  private RevertApproval approval;

  public RevertResourcesCommand(SVNWorkspaceRoot root, IResource[] resources) {
    this.root = root;
    this.resources = resources;
  }

  // Keep the historical display order. Siblings can sort between a folder and a descendant.
  public static final Comparator resourceComparator =
      new Comparator() {
        Collator collator = Collator.getInstance();

        public boolean equals(Object obj) {
          return false;
        }

        public int compare(Object o1, Object o2) {
          IResource resource0 = (IResource) o1;
          IResource resource1 = (IResource) o2;
          return collator.compare(
              resource0.getFullPath().toString(), resource1.getFullPath().toString());
        }
      };

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.core.commands.ISVNCommand#run(org.eclipse.core.runtime.IProgressMonitor)
   */
  public void run(IProgressMonitor monitor) throws SVNException {
    monitor = IProgressMonitor.nullSafe(monitor);
    checkCanceled(monitor);
    final Set<IResource> propertiesOnlyFolders = new LinkedHashSet<IResource>();
    Set<IPath> revertedAdds = new HashSet<>();
    Arrays.sort(resources, resourceComparator);
    ISVNClientAdapter svnClient = root.getRepository().getSVNClient();
    try {
      final OperationManager operationManager = OperationManager.getInstance();
      operationManager.beginOperation(svnClient);
      // If we are doing a recursive revert, take snapshot of resources for
      // local history first.  Also remove unversioned resources.
      if (recurse && resourcesToRevert != null) {
        for (int i = 0; i < resourcesToRevert.length; i++) {
          checkCanceled(monitor);
          if (project == null || resourcesToRevert[i].getProject().equals(project)) {
            // saveLocalHistory appends zero bytes and changes a file's workspace stamp.
            // Never touch an unversioned file before verifying the user's selection.
            if (SVNStatusKind.UNVERSIONED.equals(revertStatus(svnClient, resourcesToRevert[i]))) {
              deleteUnversioned(resourcesToRevert[i], monitor);
              continue;
            }
            try {
              Util.saveLocalHistory(resourcesToRevert[i]);
            } catch (CoreException e) {
              SVNProviderPlugin.log(IStatus.ERROR, e.getMessage(), e);
            }
          }
        }
      }
      for (int i = 0; i < resources.length; i++) {
        checkCanceled(monitor);
        // Reverting an add leaves the file on disk but unversioned. Do not reinterpret a
        // duplicate or a descendant as permission to delete it, even after unrelated entries.
        IPath current = resources[i].getFullPath();
        if (alreadyReverted(current, revertedAdds)) {
          monitor.worked(100);
          continue;
        }
        SVNStatusKind status = revertStatus(svnClient, resources[i]);
        if (SVNStatusKind.ADDED.equals(status)) revertedAdds.add(current);
        if (resources[i].getType() == IResource.FOLDER && SVNStatusKind.ADDED.equals(status)) {
          checkCanceled(monitor);
          svnClient.revert(resources[i].getLocation().toFile(), true);
          propertiesOnlyFolders.add(resources[i]);
          monitor.worked(100);

          // Add the subdirectories to the list of resources which must
          // be refreshed.
          try {
            resources[i].accept(
                new IResourceVisitor() {
                  public boolean visit(IResource aResource) {
                    if (aResource.getType() == IResource.FOLDER) {
                      operationManager.onNotify(
                          aResource.getLocation().toFile(), SVNNodeKind.UNKNOWN);
                      // This is necessary for folders, that are ignored after the revert
                      propertiesOnlyFolders.add(aResource);
                    }

                    return true;
                  }
                },
                IResource.DEPTH_INFINITE,
                false);
          } catch (CoreException e) {
            SVNProviderPlugin.log(Status.WARNING, "", e);
          }
        } else {
          if (SVNStatusKind.UNVERSIONED.equals(status)) {
            deleteUnversioned(resources[i], monitor);
          } else if (SVNStatusUtils.isManaged(status)) {
            if (!recurse) {
              try {
                Util.saveLocalHistory(resources[i]);
              } catch (CoreException e) {
                SVNProviderPlugin.log(IStatus.ERROR, e.getMessage(), e);
              }
            }
            File path = resources[i].getLocation().toFile();
            checkCanceled(monitor);
            svnClient.revert(path, recurse);
            // If only properties were changed, svn 1.4.0 does not
            // notify the change. As workaround, do it manually.
            if (resources[i].getType() != IResource.FILE) {
              operationManager.onNotify(path, SVNNodeKind.UNKNOWN);
              propertiesOnlyFolders.add(resources[i]);
            }
            monitor.worked(100);
          }
        }
      }
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } finally {
      root.getRepository().returnSVNClient(svnClient);
      if (propertiesOnlyFolders.size() > 0) {
        OperationManager.getInstance().endOperation(true, propertiesOnlyFolders);
      } else {
        OperationManager.getInstance().endOperation();
      }
      monitor.done();
    }
  }

  static boolean alreadyReverted(IPath path, Set<IPath> revertedAdds) {
    if (revertedAdds.isEmpty()) return false;
    for (IPath parent = path; parent.segmentCount() > 0; parent = parent.removeLastSegments(1)) {
      if (revertedAdds.contains(parent)) return true;
    }
    return false;
  }

  private static SVNStatusKind revertStatus(ISVNClientAdapter client, IResource resource)
      throws SVNException, SVNClientException {
    LocalResourceStatus cached = SVNWorkspaceRoot.getSVNResourceFor(resource).getStatus();
    if (cached.isManaged()) return cached.getTextStatus();

    // The decorator cache may still say UNVERSIONED after an add. Never use it to authorize
    // physical deletion; re-check the actual path and distinguish unknown and ignored entries.
    if (!resource.exists()
        || resource.isLinked(IResource.CHECK_ANCESTORS)
        || resource.getLocation() == null) return SVNStatusKind.NONE;
    File path = resource.getLocation().toFile();
    ISVNStatus current = client.getSingleStatus(path);
    if (current == null || current.getTextStatus() == null || !path.equals(current.getFile()))
      return SVNStatusKind.NONE;
    return current.getTextStatus();
  }

  public void setApproval(RevertApproval approval) {
    this.approval = approval;
  }

  private void deleteUnversioned(IResource resource, IProgressMonitor monitor)
      throws SVNException {
    checkCanceled(monitor);
    try {
      if (approval != null) approval.verify(resource, monitor);
      checkCanceled(monitor);
      resource.delete(IResource.KEEP_HISTORY, monitor);
    } catch (CoreException ex) {
      throw SVNException.wrapException(ex);
    }
  }

  // JavaHL revert does not take a progress monitor. Do not start the next destructive
  // operation if the user cancelled during status lookup or local history collection.
  private static void checkCanceled(IProgressMonitor monitor) {
    if (monitor.isCanceled()) throw new OperationCanceledException();
  }

  public void setRecurse(boolean recurse) {
    this.recurse = recurse;
  }

  public void setResourcesToRevert(IResource[] resourcesToRevert) {
    this.resourcesToRevert = resourcesToRevert;
  }

  public void setProject(IProject project) {
    this.project = project;
  }
}
