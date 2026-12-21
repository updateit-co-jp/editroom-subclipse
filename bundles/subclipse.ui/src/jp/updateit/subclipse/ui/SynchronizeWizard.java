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
package jp.updateit.subclipse.ui;

import org.eclipse.core.resources.IResource;
import org.eclipse.jface.wizard.IWizard;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.team.ui.TeamUI;
import org.eclipse.team.ui.synchronize.ISynchronizeParticipant;
import org.eclipse.team.ui.synchronize.SubscriberParticipant;
import jp.updateit.subclipse.core.sync.SVNWorkspaceSubscriber;
import jp.updateit.subclipse.ui.internal.GlobalRefreshResourceSelectionPage;
import jp.updateit.subclipse.ui.subscriber.SVNSynchronizeParticipant;

public class SynchronizeWizard extends Wizard {
  private GlobalRefreshResourceSelectionPage selectionPage;
  private IWizard importWizard;

  public SynchronizeWizard() {
    setDefaultPageImageDescriptor(
        SVNUIPlugin.getPlugin().getImageDescriptor(ISVNUIConstants.IMG_WIZBAN_SYNCH));
    setNeedsProgressMonitor(false);
  }

  /* (non-Javadoc)
   * @see org.eclipse.jface.wizard.Wizard#getWindowTitle()
   */
  public String getWindowTitle() {
    return Policy.bind("GlobalRefreshSubscriberPage.0"); // $NON-NLS-1$
  }

  /* (non-Javadoc)
   * @see org.eclipse.jface.wizard.Wizard#addPages()
   */
  public void addPages() {
    selectionPage =
        new GlobalRefreshResourceSelectionPage(SVNWorkspaceSubscriber.getInstance().roots());
    selectionPage.setTitle(
        jp.updateit.subclipse.ui.Policy.bind("SynchronizeWizard.title")); // $NON-NLS-1$
    selectionPage.setMessage(
        jp.updateit.subclipse.ui.Policy.bind("SynchronizeWizard.message")); // $NON-NLS-1$
    addPage(selectionPage);
  }

  /* (non-Javadoc)
   * @see org.eclipse.jface.wizard.IWizard#performFinish()
   */
  public boolean performFinish() {
    if (importWizard != null) {
      return importWizard.performFinish();
    } else {
      if (!selectionPage.validateSelection()) return false;
      IResource[] resources = selectionPage.getRootResources();
      if (resources.length == 0) return false;
      SubscriberParticipant participant =
          new SVNSynchronizeParticipant(selectionPage.getSynchronizeScope());
      TeamUI.getSynchronizeManager()
          .addSynchronizeParticipants(new ISynchronizeParticipant[] {participant});
      // We don't know in which site to show progress because a participant could actually be
      // shown in multiple sites.
      participant.run(null /* no site */);
      return true;
    }
  }
}
