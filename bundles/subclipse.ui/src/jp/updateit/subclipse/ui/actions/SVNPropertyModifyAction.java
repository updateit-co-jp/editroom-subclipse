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
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.svnproperties.SvnPropertiesView;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizard;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardDialog;
import jp.updateit.subclipse.ui.wizards.dialogs.SvnWizardSetPropertyPage;
import org.tigris.subversion.svnclientadapter.ISVNProperty;

/** action to modify a property */
public class SVNPropertyModifyAction extends SVNPropertyAction {

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#execute(org.eclipse.jface.action.IAction)
   */
  protected void execute(IAction action) throws InvocationTargetException, InterruptedException {
    run(
        new IRunnableWithProgress() {
          public void run(IProgressMonitor monitor)
              throws InterruptedException, InvocationTargetException {
            ISVNProperty[] properties = getSelectedSvnProperties();
            if (properties.length != 1) return;
            ISVNProperty svnProperty = properties[0];
            ISVNLocalResource svnResource = requireTarget(svnProperty, null);
            SvnWizardSetPropertyPage setPropertyPage =
                new SvnWizardSetPropertyPage(svnResource, svnProperty);
            SvnWizard wizard = new SvnWizard(setPropertyPage);
            SvnWizardDialog dialog = new SvnWizardDialog(getShell(), wizard);
            wizard.setParentDialog(dialog);
            if (dialog.open() != SvnWizardDialog.OK) return;
            svnResource = requireTarget(svnProperty, svnResource);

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

  /* (non-Javadoc)
   * @see org.eclipse.team.internal.ui.actions.TeamAction#isEnabled()
   */
  protected boolean isEnabled() throws TeamException {
    return getSelectedSvnProperties().length == 1;
  }

  /*
   * (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#getErrorTitle()
   */
  protected String getErrorTitle() {
    return Policy.bind("SVNPropertyModifyAction.modify"); // $NON-NLS-1$
  }
}
