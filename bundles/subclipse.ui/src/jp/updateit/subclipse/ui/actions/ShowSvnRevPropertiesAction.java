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
import org.eclipse.jface.action.IAction;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.svnproperties.SvnRevPropertiesView;

/** Action for Show svn revision properties */
public class ShowSvnRevPropertiesAction extends WorkbenchWindowAction {

  protected void execute(IAction action) throws InvocationTargetException, InterruptedException {
    if (action != null && !action.isEnabled()) {
      action.setEnabled(true);
    } else {
      if (getSelectedResources() != null && getSelectedResources().length > 0) {
        IResource resource = (IResource) getSelectedResources()[0];
        final ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
        try {
          SvnRevPropertiesView view = (SvnRevPropertiesView) showView(SvnRevPropertiesView.VIEW_ID);
          if (view != null) {
            view.showSvnProperties(svnResource);
            view.refresh();
          }
        } catch (SVNException e) {
          throw new InvocationTargetException(e);
        }
      }
    }
  }

  protected boolean isEnabledForAddedResources() {
    return true;
  }

  protected boolean isEnabledForIgnoredResources() {
    return false;
  }

  protected boolean isEnabledForInaccessibleResources() {
    return false;
  }

  protected boolean isEnabledForManagedResources() {
    return true;
  }

  protected boolean isEnabledForMultipleResources() {
    return false;
  }

  protected boolean isEnabledForUnmanagedResources() {
    return false;
  }

  /*
   * @see jp.updateit.subclipse.ui.actions.ReplaceableIconAction#getImageId()
   */
  protected String getImageId() {
    return ISVNUIConstants.IMG_MENU_SHOWPROPERTY; // just re-use regular properties icon
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#needsToSaveDirtyEditors()
   */
  @Override
  protected boolean needsToSaveDirtyEditors() {
    return false;
  }
}
