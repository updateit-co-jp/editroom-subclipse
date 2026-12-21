/**
 * ***************************************************************************** Copyright (c) 2005,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
package jp.updateit.subclipse.ui.operations;

import java.io.File;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.ui.IWorkbenchPart;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.commands.ImportCommand;
import jp.updateit.subclipse.ui.Policy;

public class ImportOperation extends SVNOperation {
  private File directory;
  private ISVNRemoteFolder folder;
  private String commitComment;
  private boolean recurse;

  public ImportOperation(
      IWorkbenchPart part,
      ISVNRemoteFolder folder,
      File directory,
      String comment,
      boolean recurse) {
    super(part);
    this.folder = folder;
    this.directory = directory;
    this.commitComment = comment;
    this.recurse = recurse;
  }

  protected String getTaskName() {
    return Policy.bind("ImportOperation.taskName"); // $NON-NLS-1$;
  }

  protected String getTaskName(SVNTeamProvider provider) {
    return Policy.bind("ImportOperation.0", directory.toString()); // $NON-NLS-1$  	
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.operations.SVNOperation#execute(org.eclipse.core.runtime.IProgressMonitor)
   */
  protected void execute(IProgressMonitor monitor) throws SVNException, InterruptedException {

    monitor.beginTask(null, 100);
    try {
      ImportCommand command = new ImportCommand(folder, directory, commitComment, recurse);
      command.run(monitor);
    } catch (SVNException e) {
      if (e.operationInterrupted()) {
        showCancelledMessage();
      } else {
        collectStatus(e.getStatus());
      }
    } finally {
      monitor.done();
    }
  }
}
