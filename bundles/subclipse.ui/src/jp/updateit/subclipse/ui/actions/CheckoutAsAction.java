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

import java.lang.reflect.InvocationTargetException;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.wizard.WizardDialog;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.ui.ISVNUIConstants;
import jp.updateit.subclipse.ui.WorkspacePathValidator;
import jp.updateit.subclipse.ui.wizards.CheckoutWizard;
import jp.updateit.subclipse.ui.wizards.ClosableWizardDialog;

/**
 * Add a remote resource to the workspace. Current implementation: - Works only for remote folders -
 * prompt for project name
 */
public class CheckoutAsAction extends SVNAction {

  /*
   * @see TeamAction#isEnabled()
   */
  protected boolean isEnabled() {
    //        return getSelectedRemoteFolders().length == 1;
    return getSelectedRemoteFolders().length > 0;
  }

  /*
   * @see IActionDelegate#run(IAction)
   */
  public void execute(IAction action) throws InvocationTargetException, InterruptedException {
    if (!WorkspacePathValidator.validateWorkspacePath()) return;
    final ISVNRemoteFolder[] folders = getSelectedRemoteFolders();

    CheckoutWizard wizard = new CheckoutWizard(folders);
    WizardDialog dialog = new ClosableWizardDialog(shell, wizard);
    dialog.open();
  }

  /*
   * @see jp.updateit.subclipse.ui.actions.ReplaceableIconAction#getImageId()
   */
  protected String getImageId() {
    return ISVNUIConstants.IMG_MENU_CHECKOUTAS;
  }
}
