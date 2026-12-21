/**
 * ***************************************************************************** Copyright (c) 2004,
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
package jp.updateit.subclipse.ui.operations;

import java.io.IOException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.team.core.TeamException;
import org.eclipse.ui.IWorkbenchPart;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.resources.LocalResourceStatus;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import org.tigris.subversion.svnclientadapter.SVNUrl;

/** @author Panagiotis K */
public class ReplaceOperation extends UpdateOperation {

  private final SVNRevision revision;
  private final ReplaceApproval approval;
  private IResource[] resourcesToUpdate;

  /**
   * @param part
   * @param resources
   */
  public ReplaceOperation(IWorkbenchPart part, IResource[] resources, SVNRevision revision) {
    this(part, resources, revision, null);
  }

  public ReplaceOperation(
      IWorkbenchPart part, IResource[] resources, SVNRevision revision, ReplaceApproval approval) {
    super(part, resources, revision);
    this.revision = revision;
    this.approval = approval != null ? approval : new ReplaceApproval(resources);
  }

  /**
   * @param part
   * @param resource
   */
  public ReplaceOperation(IWorkbenchPart part, IResource resource, SVNRevision revision) {
    this(part, new IResource[] {resource}, revision);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.internal.ccvs.ui.operations.CVSOperation#getTaskName()
   */
  protected String getTaskName() {
    return Policy.bind("ReplaceOperation.taskName"); // $NON-NLS-1$;
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.internal.ccvs.ui.operations.RepositoryProviderOperation#getTaskName(org.eclipse.team.internal.ccvs.core.CVSTeamProvider)
   */
  protected String getTaskName(SVNTeamProvider provider) {
    return Policy.bind("ReplaceOperation.0", provider.getProject().getName()); // $NON-NLS-1$
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.operations.RepositoryProviderOperation#execute(jp.updateit.subclipse.core.SVNTeamProvider, org.eclipse.core.resources.IResource[], org.eclipse.core.runtime.IProgressMonitor)
   */
  protected void execute(SVNTeamProvider provider, IResource[] resources, IProgressMonitor monitor)
      throws SVNException, InterruptedException {
    monitor.beginTask(null, resources.length);
    try {
      boolean removeUnAdded =
          SVNUIPlugin.getPlugin()
              .getPreferenceStore()
              .getBoolean(ISVNUIConstants.PREF_REMOVE_UNADDED_RESOURCES_ON_REPLACE);
      boolean update = !SVNRevision.BASE.equals(revision);
      boolean checked = false;
      for (IResource resource : resources) {
        checkCanceled(monitor);
        long stamp = resource.getModificationStamp();
        if (!approval.matches(resource))
          throw new SVNException(Policy.bind("ReplaceOperation.changed"));
        ISVNLocalResource local = SVNWorkspaceRoot.getSVNResourceFor(resource);
        boolean delete = removeUnAdded && !local.isManaged();
        boolean revert = !delete && local.isDirty();
        // Revert to BASE first to avoid merging incoming changes into the local edit.
        checkCanceled(monitor);
        try (ReplaceRecovery backup =
            update && revert && resource instanceof IFile
                ? ReplaceRecovery.capture(resource, local.getRepository(), monitor)
                : null) {
          checkCanceled(monitor);
          // Save the original bytes before the potentially slow remote check.
          if (update && !checked && (delete || revert)) {
            // The repository root may be unreadable and the selected child may have been deleted.
            ISVNLocalResource project =
                SVNWorkspaceRoot.getSVNResourceFor(provider.getProject());
            if (!verifyRevision(
                project.getRepository(), project.getUrl(), revision, monitor)) {
              throw new SVNException(Policy.bind("ReplaceOperation.unavailable"));
            }
            checked = true;
          }
          if ((delete || revert) && !approval.matchesContent(resource, backup, monitor))
            throw new SVNException(Policy.bind("ReplaceOperation.changed"));
          if (backup != null) backup.verifySaved(monitor);
          if ((delete || revert)
              && resource instanceof IFile
              && (resource.getModificationStamp() != stamp
                  || !resource.isSynchronized(IResource.DEPTH_ZERO))) {
            throw new SVNException(Policy.bind("ReplaceOperation.changed"));
          }
          if (delete) {
            // isManaged() reads the decoration cache. Recheck the working copy in case
            // an add or ignore rule was applied without modifying the file itself.
            if (!resource.isAccessible()
                || resource.isLinked(IResource.CHECK_ANCESTORS)
                || resource.getLocation() == null) {
              throw new SVNException(Policy.bind("ReplaceOperation.changed"));
            }
            LocalResourceStatus current = SVNWorkspaceRoot.peekResourceStatusFor(resource);
            checkCanceled(monitor);
            if (current == null
                || !SVNStatusKind.UNVERSIONED.equals(current.getTextStatus())
                || resource.getModificationStamp() != stamp) {
              throw new SVNException(Policy.bind("ReplaceOperation.changed"));
            }
            if (!approval.matchesDeletion(resource, monitor))
              throw new SVNException(Policy.bind("ReplaceOperation.changed"));
            checkCanceled(monitor);
            resource.delete(false, monitor);
          } else if (revert) {
            local.revert();
            if (backup != null) backup.rememberRevertedContent();
          }
          if (update) {
            long revertedAt = resource.getModificationStamp();
            try {
              checkCanceled(monitor);
              runUpdate(provider, new IResource[] {resource}, Policy.subMonitorFor(monitor, 1));
            } catch (TeamException | InterruptedException | RuntimeException e) {
              if (backup != null) backup.restoreIfSafe(revertedAt, e);
              throw e;
            }
          } else {
            monitor.worked(1);
          }
        }
      }
    } catch (SVNException e) {
      if (e.operationInterrupted()) throw new InterruptedException();
      throw e;
    } catch (CoreException | IOException e) {
      throw SVNException.wrapException(e);
    } finally {
      monitor.done();
    }
  }

  static boolean verifyRevision(
      ISVNRepositoryLocation repository, SVNUrl project, SVNRevision revision, IProgressMonitor monitor)
      throws SVNException, InterruptedException {
    checkCanceled(monitor);
    if (repository == null || project == null) return false;
    boolean available;
    ISVNClientAdapter client = repository.getSVNClient();
    try {
      checkCanceled(monitor);
      available = client.getInfo(project, revision, revision) != null;
    } catch (SVNClientException e) {
      throw SVNException.wrapException(e);
    } finally {
      repository.returnSVNClient(client);
    }
    checkCanceled(monitor);
    return available;
  }

  private static void checkCanceled(IProgressMonitor monitor) throws InterruptedException {
    if (monitor.isCanceled()) throw new InterruptedException();
  }

  public void setResourcesToUpdate(IResource[] resourcesToUpdate) {
    this.resourcesToUpdate = resourcesToUpdate;
  }
}
