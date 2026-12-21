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
package jp.updateit.subclipse.ui.actions;

import java.lang.reflect.InvocationTargetException;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.action.IAction;
import org.eclipse.team.core.TeamException;
import org.eclipse.ui.PlatformUI;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.operations.ReplaceApproval;
import jp.updateit.subclipse.ui.operations.ReplaceOperation;
import org.tigris.subversion.svnclientadapter.SVNRevision;

public class ReplaceWithRemoteAction extends WorkspaceAction {

  private final SVNRevision revision;
  private ReplaceApproval approval;
  private boolean confirming;

  public ReplaceWithRemoteAction() {
    this.revision = SVNRevision.HEAD;
  }

  public ReplaceWithRemoteAction(SVNRevision revision) {
    this.revision = revision;
  }

  @Override
  void beforeOverwritePrompt(IResource[] resources) throws SVNException, InterruptedException {
    ReplaceApproval snapshot = new ReplaceApproval(resources);
    boolean removeUnversioned =
        SVNUIPlugin.getPlugin()
            .getPreferenceStore()
            .getBoolean(ISVNUIConstants.PREF_REMOVE_UNADDED_RESOURCES_ON_REPLACE);
    try {
      PlatformUI.getWorkbench()
          .getProgressService()
          .run(
              true,
              true,
              monitor -> {
                try {
                  snapshot.capture(removeUnversioned, monitor);
                } catch (CoreException e) {
                  throw new InvocationTargetException(e);
                }
              });
      approval = snapshot;
    } catch (InvocationTargetException e) {
      if (e.getCause() instanceof SVNException svn) throw svn;
      throw SVNException.wrapException(e);
    }
  }

  @Override
  public void execute(IAction action) throws InvocationTargetException, InterruptedException {
    if (confirming) return;
    confirming = true;
    approval = null;
    try {
      IResource[] resources = checkOverwriteOfDirtyResources(getSelectedResources());
      if (resources.length == 0) return;
      new ReplaceOperation(getTargetPart(), resources, revision, approval).run();
    } catch (TeamException e) {
      throw new InvocationTargetException(e);
    } finally {
      approval = null;
      confirming = false;
    }
  }

  /** @see org.eclipse.team.internal.ccvs.ui.actions.CVSAction#getErrorTitle() */
  protected String getErrorTitle() {
    return Policy.bind("ReplaceWithRemoteAction.problemMessage"); // $NON-NLS-1$
  }

  /** @see org.eclipse.team.internal.ccvs.ui.actions.WorkspaceAction#isEnabledForAddedResources() */
  protected boolean isEnabledForAddedResources() {
    return false;
  }
}
