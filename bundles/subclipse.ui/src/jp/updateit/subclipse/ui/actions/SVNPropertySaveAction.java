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

import java.io.ByteArrayInputStream;
import java.lang.reflect.InvocationTargetException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceRuleFactory;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.MultiRule;
import org.eclipse.jface.action.IAction;
import org.eclipse.team.core.TeamException;
import org.eclipse.ui.dialogs.SaveAsDialog;
import jp.updateit.subclipse.ui.Policy;
import org.tigris.subversion.svnclientadapter.ISVNProperty;

/** action to save a property */
public class SVNPropertySaveAction extends SVNPropertyAction {

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.SVNAction#execute(org.eclipse.jface.action.IAction)
   */
  protected void execute(IAction action) throws InvocationTargetException, InterruptedException {
    ISVNProperty[] properties = getSelectedSvnProperties();
    if (properties.length != 1) return;
    ISVNProperty svnProperty = properties[0];

    SaveAsDialog dialog = new SaveAsDialog(getShell());

    IWorkspace workspace = ResourcesPlugin.getWorkspace();
    PropertySaveChanges changes = new PropertySaveChanges();
    workspace.addResourceChangeListener(changes, IResourceChangeEvent.POST_CHANGE);
    try {
      if (dialog.open() != SaveAsDialog.OK) return;

      IFile file = workspace.getRoot().getFile(dialog.getResult());
      byte[] value = svnProperty.getData();
      // SaveAsDialog does not say whether it confirmed an overwrite. A concurrent Eclipse
      // write can make a new file look like an approved, already synchronized destination.
      IWorkspaceRunnable save =
          monitor -> {
            if (changes.mayHaveChanged(file.getFullPath())) {
              throw new CoreException(
                  Status.error(Policy.bind("SVNPropertySaveAction.targetChanged"))); // $NON-NLS-1$
            }
            ByteArrayInputStream input = new ByteArrayInputStream(value);
            if (file.exists()) {
              file.setContents(input, IResource.KEEP_HISTORY, monitor);
            } else {
              file.create(input, IResource.NONE, monitor);
            }
          };
      IResourceRuleFactory rules = workspace.getRuleFactory();
      workspace.run(
          save,
          MultiRule.combine(rules.createRule(file), rules.modifyRule(file)),
          IWorkspace.AVOID_UPDATE,
          null);
    } catch (CoreException e) {
      throw new InvocationTargetException(e);
    } finally {
      workspace.removeResourceChangeListener(changes);
    }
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
    return Policy.bind("SVNPropertySaveAction.save"); // $NON-NLS-1$
  }
}
