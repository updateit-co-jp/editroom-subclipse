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

package jp.updateit.subclipse.ui.subscriber;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.eclipse.compare.structuremergeviewer.IDiffElement;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.team.core.synchronize.SyncInfoSet;
import org.eclipse.team.ui.synchronize.ISynchronizePageConfiguration;
import org.eclipse.ui.actions.WorkspaceModifyOperation;
import jp.updateit.editroom.subclipse.core.MergedFileRecovery;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNTeamProvider;
import jp.updateit.subclipse.core.resources.LocalResource;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.SVNUIPlugin;
import jp.updateit.subclipse.ui.operations.UpdateOperation;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNProperty;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;

public class MarkMergedSynchronizeOperation extends SVNSynchronizeOperation {

  public static final int PROGRESS_DIALOG = 1;
  public static final int PROGRESS_BUSYCURSOR = 2;

  public MarkMergedSynchronizeOperation(
      ISynchronizePageConfiguration configuration, IDiffElement[] elements) {
    super(configuration, elements);
  }

  protected boolean promptForConflictHandling(Shell shell, SyncInfoSet syncSet) {
    return true;
  }

  protected void run(SVNTeamProvider provider, SyncInfoSet set, final IProgressMonitor monitor)
      throws InvocationTargetException, InterruptedException {
    final IResource[] resources = set.getResources();
    run(
        new WorkspaceModifyOperation() {
          protected void execute(IProgressMonitor mon)
              throws CoreException, InvocationTargetException, InterruptedException {
            for (int i = 0; i < resources.length; i++) {
              final IResource resource = resources[i];
              try {
                if (!markMerged(
                    resource,
                    () -> new UpdateOperation(getPart(), resource, SVNRevision.HEAD).run(monitor),
                    monitor::isCanceled)) return;
              } catch (CoreException
                  | InvocationTargetException
                  | InterruptedException
                  | RuntimeException e) {
                throw e; // Reported by the caller. The merged file is back in place.
              } catch (Exception e) {
                String message = getMessage(resource, e);
                SVNUIPlugin.log(IStatus.ERROR, message, e);
                showErrorMessage(message);
                return;
              }
            }
          }
        },
        true /* cancelable */,
        PROGRESS_BUSYCURSOR);
  }

  interface Update {
    void run() throws Exception;
  }

  /** Make the update the new base of the merged file. Return false if canceled. */
  static boolean markMerged(IResource resource, Update update, BooleanSupplier canceled)
      throws Exception {
    ISVNLocalResource svnResource = SVNWorkspaceRoot.getSVNResourceFor(resource);
    Throwable failure = null;
    try {
      return MergedFileRecovery.run(
          resource.getLocation().toFile().toPath(),
          new MergedWorkingCopy(svnResource, update),
          canceled);
    } catch (Exception | Error e) {
      failure = e;
      throw e;
    } finally {
      // Do not let a workspace refresh failure hide a recovery path the user needs.
      try {
        resource.getParent().refreshLocal(IResource.DEPTH_ONE, null);
      } catch (CoreException | RuntimeException e) {
        if (failure != null) failure.addSuppressed(e);
        else throw e;
      }
    }
  }

  private static final class MergedWorkingCopy implements MergedFileRecovery.WorkingCopy {
    private final ISVNLocalResource resource;
    private final Update update;

    MergedWorkingCopy(ISVNLocalResource resource, Update update) {
      this.resource = resource;
      this.update = update;
    }

    /** Ask SVN rather than the status cache, which does not see changes by other programs yet. */
    private ISVNStatus status() throws Exception {
      ISVNClientAdapter client = resource.getRepository().getSVNClient();
      try {
        return client.getSingleStatus(resource.getFile());
      } finally {
        resource.getRepository().returnSVNClient(client);
      }
    }

    public boolean hasPropertyChanges() throws Exception {
      SVNStatusKind kind = status().getPropStatus();
      return SVNStatusKind.MODIFIED.equals(kind) || SVNStatusKind.CONFLICTED.equals(kind);
    }

    public Map<String, byte[]> properties() throws Exception {
      Map<String, byte[]> properties = new LinkedHashMap<>();
      for (ISVNProperty property : resource.getSvnProperties()) {
        properties.put(property.getName(), property.getData());
      }
      return properties;
    }

    public void setProperty(String name, Path value) throws Exception {
      resource.setSvnProperty(name, value.toFile(), false);
    }

    public void deleteProperty(String name) throws Exception {
      resource.deleteSvnProperty(name, false);
    }

    public void revert() throws Exception {
      if (resource instanceof LocalResource) ((LocalResource) resource).revert(false);
      else resource.revert();
    }

    public void update() throws Exception {
      update.run();
    }

    public boolean isUnmodified() throws Exception {
      return SVNStatusKind.NORMAL.equals(status().getTextStatus());
    }
  }

  protected boolean canRunAsJob() {
    return true;
  }

  protected String getJobName() {
    return Policy.bind("SyncAction.markMerged");
  }

  private static String getMessage(IResource resource, Exception e) {
    String file = resource.getFullPath().toString();
    if (e instanceof MergedFileRecovery.RecoveryException recovery) {
      return Policy.bind(
          "MarkMerged.recover", // $NON-NLS-1$
          new Object[] {file, recovery.getBackup().toString(), getReason(e.getCause())});
    }
    if (e instanceof MergedFileRecovery.ChangedException) {
      return Policy.bind("MarkMerged.changed", file); // $NON-NLS-1$
    }
    return Policy.bind("MarkMerged.failed", file, getReason(e)); // $NON-NLS-1$
  }

  private static String getReason(Throwable e) {
    return e.getLocalizedMessage() == null ? e.toString() : e.getLocalizedMessage();
  }

  private void showErrorMessage(final String message) {
    Display.getDefault()
        .syncExec(
            new Runnable() {
              public void run() {
                MessageDialog.openError(
                    Display.getDefault().getActiveShell(),
                    Policy.bind("SyncAction.markMerged"), // $NON-NLS-1$
                    message);
              }
            });
  }

  protected final void run(
      final IRunnableWithProgress runnable, boolean cancelable, int progressKind)
      throws InvocationTargetException, InterruptedException {
    final Exception[] exceptions = new Exception[] {null};

    // Ensure that no repository view refresh happens until after the action
    final IRunnableWithProgress innerRunnable =
        new IRunnableWithProgress() {
          public void run(IProgressMonitor monitor)
              throws InvocationTargetException, InterruptedException {
            SVNUIPlugin.getPlugin().getRepositoryManager().run(runnable, monitor);
          }
        };

    switch (progressKind) {
      case PROGRESS_BUSYCURSOR:
        BusyIndicator.showWhile(
            Display.getCurrent(),
            new Runnable() {
              public void run() {
                try {
                  innerRunnable.run(new NullProgressMonitor());
                } catch (InvocationTargetException e) {
                  exceptions[0] = e;
                } catch (InterruptedException e) {
                  exceptions[0] = e;
                }
              }
            });
        break;
      case PROGRESS_DIALOG:
      default:
        new ProgressMonitorDialog(getShell())
            .run(true, cancelable, /*cancelable, true, */ innerRunnable);
        break;
    }
    if (exceptions[0] != null) {
      if (exceptions[0] instanceof InvocationTargetException)
        throw (InvocationTargetException) exceptions[0];
      else throw (InterruptedException) exceptions[0];
    }
  }
}
