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
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.team.core.TeamException;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.dialogs.DeletePropertyDialog;
import jp.updateit.subclipse.ui.svnproperties.SvnPropertiesView;
import org.tigris.subversion.svnclientadapter.ISVNProperty;

/** Action to delete one or more properties. */
public class SVNPropertyDeleteAction extends SVNPropertyAction {

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#execute(org.eclipse.jface.action.IAction)
   */
  protected void execute(IAction action) throws InvocationTargetException, InterruptedException {

    run(
        new IRunnableWithProgress() {
          public void run(IProgressMonitor monitor)
              throws InterruptedException, InvocationTargetException {
            ISVNProperty[] svnProperties = getSelectedSvnProperties();

            if (svnProperties.length == 0) return;
            ISVNLocalResource[] targets = new ISVNLocalResource[svnProperties.length];
            for (int i = 0; i < svnProperties.length; i++) {
              targets[i] = requireTarget(svnProperties[i], null);
            }
            boolean directory = targets[0].isFolder();

            String message;
            if (svnProperties.length == 1) {
              message =
                  Policy.bind(
                      "SVNPropertyDeleteAction.confirmSingle",
                      svnProperties[0].getName()); // $NON-NLS-1$
            } else {
              message =
                  Policy.bind(
                      "SVNPropertyDeleteAction.confirmMultiple",
                      Integer.toString(svnProperties.length)); // $NON-NLS-1$
            }

            DeletePropertyDialog dialog = new DeletePropertyDialog(getShell(), message, directory);
            if (dialog.open() != DeletePropertyDialog.OK) return;

            // Check the entire selection before changing the first property.
            for (int i = 0; i < svnProperties.length; i++) {
              targets[i] = requireTarget(svnProperties[i], targets[i]);
            }
            try {
              for (int i = 0; i < svnProperties.length; i++) {
                targets[i].deleteSvnProperty(svnProperties[i].getName(), dialog.isRecurse());
              }
            } catch (SVNException e) {
              throw new InvocationTargetException(e);
            } finally {
              SvnPropertiesView.refreshView();
            }
          }
        },
        false /* cancelable */,
        PROGRESS_BUSYCURSOR);
  }

  /* (non-Javadoc)
   * @see org.eclipse.team.internal.ui.actions.TeamAction#isEnabled()
   */
  protected boolean isEnabled() throws TeamException {
    return getSelectedSvnProperties().length > 0;
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#getErrorTitle()
   */
  protected String getErrorTitle() {
    return Policy.bind("SVNPropertyDeleteAction.delete"); // $NON-NLS-1$
  }

  /*
   * @see jp.updateit.subclipse.ui.actions.ReplaceableIconAction#getImageId()
   */
  protected String getImageId() {
    return ISVNUIConstants.IMG_MENU_PROPDELETE;
  }
}
