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

import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.ui.IWorkbenchPart;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.commands.MergeCommand;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNRevisionRange;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public class MergeOperation extends RepositoryProviderOperation {
  private final SVNUrl svnUrl1;
  private final SVNUrl svnUrl2;

  private final SVNRevisionRange[] ranges;

  private boolean force = false;
  private boolean ignoreAncestry = false;
  private boolean recurse = true;

  public MergeOperation(
      IWorkbenchPart part,
      IResource[] resources,
      SVNUrl svnUrl1,
      SVNRevision svnRevision1,
      SVNUrl svnUrl2,
      SVNRevision svnRevision2) {
    super(part, resources);
    this.svnUrl1 = svnUrl1;
    this.svnUrl2 = svnUrl2;
    ranges = new SVNRevisionRange[] {new SVNRevisionRange(svnRevision1, svnRevision2)};
  }

  /** Apply disjoint history selections in order, under one workspace rule and progress monitor. */
  public MergeOperation(
      IWorkbenchPart part, IResource[] resources, SVNUrl url, SVNRevisionRange[] ranges) {
    super(part, resources);
    svnUrl1 = url;
    svnUrl2 = url;
    this.ranges = ranges.clone();
  }

  protected String getTaskName() {
    return Policy.bind("MergeOperation.taskName"); // $NON-NLS-1$;
  }

  protected String getTaskName(SVNTeamProvider provider) {
    return Policy.bind(
        "MergeOperation.0", provider.getProject().getName()); // $NON-NLS-1$
  }

  protected void execute(SVNTeamProvider provider, IResource[] resources, IProgressMonitor monitor)
      throws SVNException, InterruptedException {
    SubMonitor progress = SubMonitor.convert(monitor, ranges.length);
    try {
      for (SVNRevisionRange range : ranges) {
        if (progress.isCanceled()) return;
        MergeCommand command =
            new MergeCommand(
                provider.getSVNWorkspaceRoot(),
                resources[0],
                svnUrl1,
                range.getFromRevision(),
                svnUrl2,
                range.getToRevision());
        command.setForce(force);
        command.setIgnoreAncestry(ignoreAncestry);
        command.setRecurse(recurse);
        command.run(progress.split(1));
      }
    } catch (SVNException e) {
      if (e.operationInterrupted()) {
        showCancelledMessage();
      } else {
        collectStatus(e.getStatus());
      }
    } finally {
      progress.done();
    }
  }

  public void setForce(boolean force) {
    this.force = force;
  }

  public void setIgnoreAncestry(boolean ignoreAncestry) {
    this.ignoreAncestry = ignoreAncestry;
  }

  public void setRecurse(boolean recurse) {
    this.recurse = recurse;
  }
}
