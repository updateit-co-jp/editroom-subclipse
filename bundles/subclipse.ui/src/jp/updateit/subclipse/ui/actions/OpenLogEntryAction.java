/**
 * ***************************************************************************** Copyright (c) 2005,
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
import org.eclipse.ui.IEditorDescriptor;
import org.eclipse.ui.IEditorRegistry;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import jp.updateit.subclipse.core.ISVNRemoteFile;
import jp.updateit.subclipse.core.ISVNRemoteResource;
import jp.updateit.subclipse.core.resources.RemoteResource;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.editor.RemoteFileEditorInput;
import jp.updateit.subclipse.ui.editor.RemoteJavaEditorContext;
import org.tigris.subversion.svnclientadapter.SVNRevision;

public class OpenLogEntryAction extends SVNAction {

  /*
   * @see SVNAction#execute(IAction)
   */
  public void execute(IAction action) throws InterruptedException, InvocationTargetException {
    run(
        new IRunnableWithProgress() {
          public void run(IProgressMonitor monitor) throws InvocationTargetException {
            IWorkbench workbench = SVNUIPlugin.getPlugin().getWorkbench();
            IEditorRegistry registry = workbench.getEditorRegistry();
            IWorkbenchPage page = workbench.getActiveWorkbenchWindow().getActivePage();
            final ISVNRemoteResource[] entries = getSelectedRemoteResources();
            for (int i = 0; i < entries.length; i++) {
              ISVNRemoteResource remoteResource = entries[i];
              if (!(remoteResource instanceof ISVNRemoteFile)) continue;

              ISVNRemoteFile file = (ISVNRemoteFile) remoteResource;

              if (file instanceof RemoteResource) {
                ((RemoteResource) file).setPegRevision(SVNRevision.HEAD);
              }

              String filename = remoteResource.getName();
              IEditorDescriptor descriptor = registry.getDefaultEditor(filename);
              String id;
              if (descriptor == null) {
                id = "org.eclipse.ui.DefaultTextEditor"; // $NON-NLS-1$
              } else {
                id = descriptor.getId();
              }
              try {
                try {
                  var editor = RemoteJavaEditorContext.resolve(file, id, null);
                  var input = RemoteFileEditorInput.withContext(file, monitor, editor);
                  editor.showNotice(page.openEditor(input, editor.editorId()));
                } catch (PartInitException e) {
                  if (id.equals("org.eclipse.ui.DefaultTextEditor")) { // $NON-NLS-1$
                    throw e;
                  }
                  page.openEditor(
                      new RemoteFileEditorInput(file, monitor),
                      "org.eclipse.ui.DefaultTextEditor"); //$NON-NLS-1$
                }
              } catch (PartInitException e) {
                throw new InvocationTargetException(e);
              }
            }
          }
        },
        false,
        PROGRESS_BUSYCURSOR); //$NON-NLS-1$
  }
  /*
   * @see TeamAction#isEnabled()
   */
  protected boolean isEnabled() throws TeamException {
    ISVNRemoteResource[] resources = getSelectedRemoteResources();
    if (resources.length == 0) return false;
    if (resources[0] == null) return false;
    return true;
  }
}
