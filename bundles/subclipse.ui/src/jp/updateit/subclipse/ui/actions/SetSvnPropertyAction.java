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
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.action.IAction;
import org.eclipse.ui.actions.WorkspaceModifyOperation;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.svnproperties.SvnPropertiesView;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizard;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardDialog;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardSetPropertyPage;

/** Set a new svn property on a given resource */
public class SetSvnPropertyAction extends WorkbenchWindowAction {

  protected void execute(final IAction action)
      throws InvocationTargetException, InterruptedException {
    if (action != null && !action.isEnabled()) {
      action.setEnabled(true);
    } else {
      if (getSelectedResources().length > 0) {
        IResource resource = getSelectedResources()[0];
        ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
        SvnWizardSetPropertyPage setPropertyPage = new SvnWizardSetPropertyPage(svnResource);
        SvnWizard wizard = new SvnWizard(setPropertyPage);
        SvnWizardDialog dialog = new SvnWizardDialog(getShell(), wizard);
        wizard.setParentDialog(dialog);
        if (dialog.open() != SvnWizardDialog.OK) return;

        run(
            new WorkspaceModifyOperation() {
              public void execute(IProgressMonitor monitor)
                  throws InterruptedException, InvocationTargetException {
                try {
                  if (setPropertyPage.getPropertyValue() != null) {
                    svnResource.setSvnProperty(
                        setPropertyPage.getPropertyName(),
                        setPropertyPage.getPropertyValue(),
                        setPropertyPage.getRecurse());
                  } else {
                    svnResource.setSvnProperty(
                        setPropertyPage.getPropertyName(),
                        setPropertyPage.getPropertyFile(),
                        setPropertyPage.getRecurse());
                  }
                  SvnPropertiesView.refreshView();
                } catch (SVNException e) {
                  throw new InvocationTargetException(e);
                }
              }
            },
            false /* cancelable */,
            PROGRESS_BUSYCURSOR);
      }
    }
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#getErrorTitle()
   */
  protected String getErrorTitle() {
    return Policy.bind("SetSvnPropertyAction.set"); // $NON-NLS-1$
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#isEnabledForManagedResources()
   */
  protected boolean isEnabledForManagedResources() {
    return true;
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#isEnabledForUnmanagedResources()
   */
  protected boolean isEnabledForUnmanagedResources() {
    return false;
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#isEnabledForMultipleResources()
   */
  protected boolean isEnabledForMultipleResources() {
    return false;
  }

  /*
   * @see jp.updateit.subclipse.ui.actions.ReplaceableIconAction#getImageId()
   */
  protected String getImageId() {
    return ISVNUIConstants.IMG_MENU_PROPSET;
  }
  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#needsToSaveDirtyEditors()
   */

  @Override
  protected boolean needsToSaveDirtyEditors() {
    return false;
  }
}
