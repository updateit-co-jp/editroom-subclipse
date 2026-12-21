/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
package jp.updateit.subclipse.ui.actions;

import org.eclipse.core.resources.IResource;
import org.eclipse.jface.action.IAction;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;

/** Action for catchup/release in popup menus. */
public class SyncAction extends WorkspaceAction {

  public void execute(IAction action) {}

  protected IResource[] getResourcesToSync() {
    return getSelectedResources();
  }

  /**
   * Enable for resources that are managed (using super) or whose parent is a SVN folder.
   *
   * @see
   *     jp.updateit.subclipse.ui.actions.WorkspaceAction#isEnabledForSVNResource(jp.updateit.subclipse.core.ISVNResource)
   */
  protected boolean isEnabledForSVNResource(ISVNLocalResource svnResource) throws SVNException {
    return super.isEnabledForSVNResource(svnResource) || svnResource.getParent().isManaged();
  }
}
