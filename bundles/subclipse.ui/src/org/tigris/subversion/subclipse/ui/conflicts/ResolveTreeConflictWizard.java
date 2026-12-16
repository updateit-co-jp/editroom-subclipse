package org.tigris.subversion.subclipse.ui.conflicts;

import static org.tigris.subversion.svnclientadapter.SVNConflictDescriptor.Action.delete;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.eclipse.compare.CompareUI;
import org.eclipse.compare.internal.CompareAction;
import org.eclipse.compare.internal.CompareEditor;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartReference;
import org.tigris.subversion.subclipse.core.ISVNLocalResource;
import org.tigris.subversion.subclipse.core.ISVNRemoteResource;
import org.tigris.subversion.subclipse.core.ISVNRepositoryLocation;
import org.tigris.subversion.subclipse.core.SVNException;
import org.tigris.subversion.subclipse.core.commands.GetStatusCommand;
import org.tigris.subversion.subclipse.core.commands.RevertResourcesCommand;
import org.tigris.subversion.subclipse.core.resources.SVNTreeConflict;
import org.tigris.subversion.subclipse.core.resources.SVNWorkspaceRoot;
import org.tigris.subversion.subclipse.ui.Messages;
import org.tigris.subversion.subclipse.ui.SVNUIPlugin;
import org.tigris.subversion.subclipse.ui.compare.SVNLocalCompareInput;
import org.tigris.subversion.subclipse.ui.operations.ResolveOperation;
import org.tigris.subversion.subclipse.ui.operations.ShowDifferencesAsUnifiedDiffOperationWC;
import org.tigris.subversion.subclipse.ui.wizards.SizePersistedWizardDialog;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNConflictResolver;
import org.tigris.subversion.svnclientadapter.ISVNInfo;
import org.tigris.subversion.svnclientadapter.ISVNLogMessage;
import org.tigris.subversion.svnclientadapter.ISVNLogMessageChangePath;
import org.tigris.subversion.svnclientadapter.ISVNStatus;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNConflictVersion;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNStatusKind;
import org.tigris.subversion.svnclientadapter.SVNUrl;

public class ResolveTreeConflictWizard extends Wizard {
  private SVNTreeConflict treeConflict;
  private IWorkbenchPart targetPart;
  private ISVNLocalResource svnResource;

  private ResolveTreeConflictWizardMainPage mainPage;

  //	private ISVNClientAdapter svnClient;
  private ISVNStatus[] statuses;
  private boolean allStatuses;
  private boolean copiedToRetrieved;
  private boolean remoteCopiedToRetrieved;
  private ISVNStatus copiedTo;
  private ISVNStatus remoteCopiedTo;
  private ISVNLogMessage[] logMessages;
  private boolean added;
  private Exception mergeException;
  private Exception revertException;

  private boolean compare;

  private File mergePath;

  private ISVNClientAdapter svnClient;

  public ResolveTreeConflictWizard(SVNTreeConflict treeConflict, IWorkbenchPart targetPart) {
    super();
    this.treeConflict = treeConflict;
    this.targetPart = targetPart;
    svnResource = SVNWorkspaceRoot.getSVNResourceFor(treeConflict.getResource());
    try {
      added = svnResource.isAdded();
    } catch (SVNException e) {
      SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
    }
  }

  public void addPages() {
    super.addPages();
    setWindowTitle(Messages.ResolveTreeConflictWizard_title + treeConflict.getResource().getName());

    mainPage = new ResolveTreeConflictWizardMainPage();
    addPage(mainPage);
  }

  public boolean needsProgressMonitor() {
    return true;
  }

  public boolean performFinish() {
    if (!mainPage.validateMergeTarget()) return false;
    if (mainPage.getReplace()) {
      mergeException = null;
      try {
        BusyIndicator.showWhile(
            Display.getDefault(),
            new Runnable() {
              public void run() {
                try {
                  svnClient = svnResource.getRepository().getSVNClient();
                  File file = svnResource.getResource().getLocation().toFile();
                  svnClient.remove(new File[] {file}, true);
                  SVNUrl url =
                      new SVNUrl(
                          treeConflict.getConflictDescriptor().getSrcRightVersion().getReposURL()
                              + "/"
                              + treeConflict
                                  .getConflictDescriptor()
                                  .getSrcRightVersion()
                                  .getPathInRepos()); //$NON-NLS-1$
                  SVNRevision revision;
                  int index =
                      treeConflict
                          .getConflictDescriptor()
                          .getSrcRightVersion()
                          .toString()
                          .lastIndexOf("@"); // $NON-NLS-1$
                  if (index == -1) {
                    revision = SVNRevision.HEAD;
                  } else {
                    long number =
                        Long.parseLong(
                            treeConflict
                                .getConflictDescriptor()
                                .getSrcRightVersion()
                                .toString()
                                .substring(index + 1));
                    revision = new SVNRevision.Number(number);
                  }
                  svnClient.copy(url, file, revision);
                } catch (Exception e) {
                  mergeException = e;
                }
              }
            });
        if (mergeException != null) {
          SVNUIPlugin.log(IStatus.ERROR, mergeException.getMessage(), mergeException);
          MessageDialog.openError(
              getShell(), Messages.ResolveTreeConflictWizard_2, mergeException.getMessage());
          return false;
        }
        svnResource.getResource().refreshLocal(IResource.DEPTH_INFINITE, new NullProgressMonitor());
      } catch (Exception e) {
        SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        MessageDialog.openError(getShell(), Messages.ResolveTreeConflictWizard_2, e.getMessage());
        return false;
      }
      return true;
    }
    compare = mainPage.getCompare();
    if (mainPage.getMergeFromRepository()) {
      try {
        final SVNUrl url = new SVNUrl(mainPage.getMergeFromUrl());
        SVNRevision revision1;
        if (treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision()
            == treeConflict.getConflictDescriptor().getSrcRightVersion().getPegRevision())
          revision1 =
              new SVNRevision.Number(
                  treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision() - 1);
        else
          revision1 =
              new SVNRevision.Number(
                  treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision());
        final SVNRevision revision2 =
            new SVNRevision.Number(
                treeConflict.getConflictDescriptor().getSrcRightVersion().getPegRevision());
        if (treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision()
            == treeConflict.getConflictDescriptor().getSrcRightVersion().getPegRevision())
          revision1 =
              new SVNRevision.Number(
                  treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision() - 1);
        final IResource mergeTarget = mainPage.getMergeTarget();
        final SVNRevision rev1 = revision1;

        svnClient = svnResource.getRepository().getSVNClient();
        mergeException = null;
        BusyIndicator.showWhile(
            Display.getDefault(),
            new Runnable() {
              public void run() {
                try {
                  mergePath = mergeTarget.getLocation().toFile();
                  svnClient.merge(url, rev1, url, revision2, mergePath, true, false, false, true);
                  try {
                    // Refresh the resource after merge
                    if (mergeTarget.getParent() != null)
                      mergeTarget
                          .getParent()
                          .refreshLocal(IResource.DEPTH_INFINITE, new NullProgressMonitor());
                    else
                      mergeTarget.refreshLocal(IResource.DEPTH_INFINITE, new NullProgressMonitor());
                  } catch (CoreException e1) {
                  }
                } catch (Exception e) {
                  mergeException = e;
                }
              }
            });
        if (mergeException != null) {
          SVNUIPlugin.log(IStatus.ERROR, mergeException.getMessage(), mergeException);
          MessageDialog.openError(
              getShell(),
              Messages.ResolveTreeConflictWizard_mergeError,
              mergeException.getMessage());
          return false;
        }
      } catch (Exception e) {
        SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        MessageDialog.openError(
            getShell(), Messages.ResolveTreeConflictWizard_mergeError, e.getMessage());
        return false;
      } finally {
        svnResource.getRepository().returnSVNClient(svnClient);
      }
    }
    if (mainPage.getCompare()) {

      if (mainPage.getCompareResource2() == null) {
        ISVNLocalResource svnCompareResource = mainPage.getSvnCompareResource();
        if (svnCompareResource == null) svnCompareResource = svnResource;
        ISVNRemoteResource remoteResource = mainPage.getRemoteResource();
        try {

          File file = File.createTempFile("revision", ".diff"); // $NON-NLS-1$ //$NON-NLS-2$
          file.deleteOnExit();
          File path = new File(svnCompareResource.getResource().getLocation().toString());
          SVNUrl toUrl = remoteResource.getUrl();
          SVNRevision toRevision = remoteResource.getRevision();

          ShowDifferencesAsUnifiedDiffOperationWC operation =
              new ShowDifferencesAsUnifiedDiffOperationWC(
                  targetPart, path, toUrl, toRevision, file);
          SVNLocalCompareInput compareInput =
              new SVNLocalCompareInput(svnCompareResource, remoteResource);
          compareInput.setDiffOperation(operation);

          CompareUI.openCompareEditorOnPage(compareInput, targetPart.getSite().getPage());
          CompareCloseListener closeListener =
              new CompareCloseListener(
                  Messages.ResolveTreeConflictWizard_compare
                      + svnCompareResource.getName()
                      + " <workspace>"); //$NON-NLS-1$
          targetPart.getSite().getPage().addPartListener(closeListener);
        } catch (Exception e) {
          SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
          MessageDialog.openError(
              getShell(), Messages.ResolveTreeConflictWizard_compareError, e.getMessage());
          return false;
        }
      } else {

        ISelection selection =
            new IStructuredSelection() {
              public Object getFirstElement() {
                return mainPage.getCompareResource1();
              }

              public Iterator iterator() {
                return toList().iterator();
              }

              public int size() {
                return 2;
              }

              public Object[] toArray() {
                IResource[] compareResources = {
                  mainPage.getCompareResource1(), mainPage.getCompareResource2()
                };
                return compareResources;
              }

              public List toList() {
                List compareList = new ArrayList();
                compareList.add(mainPage.getCompareResource1());
                compareList.add(mainPage.getCompareResource2());
                return compareList;
              }

              public boolean isEmpty() {
                return false;
              }
            };
        CompareAction compareAction = new CompareAction();
        compareAction.setActivePart(null, targetPart);
        IAction action = new Action() {};
        compareAction.selectionChanged(action, selection);
        compareAction.run(selection);
        CompareCloseListener closeListener =
            new CompareCloseListener(
                Messages.ResolveTreeConflictWizard_compare2
                    + mainPage.getCompareResource1().getName()
                    + "' - '"
                    + mainPage.getCompareResource2().getName()
                    + "')"); //$NON-NLS-1$ //$NON-NLS-2$
        targetPart.getSite().getPage().addPartListener(closeListener);
      }
    }
    if (mainPage.getRevertResource() != null) {
      revertException = null;
      BusyIndicator.showWhile(
          Display.getCurrent(),
          new Runnable() {
            public void run() {
              try {
                IResource[] revertResources = {mainPage.getRevertResource()};
                RevertResourcesCommand revertCommand =
                    new RevertResourcesCommand(svnResource.getWorkspaceRoot(), revertResources);
                revertCommand.run(new NullProgressMonitor());
              } catch (Exception e) {
                revertException = e;
              }
            }
          });
      if (revertException != null) {
        SVNUIPlugin.log(IStatus.ERROR, revertException.getMessage(), revertException);
        MessageDialog.openError(
            getShell(),
            Messages.ResolveTreeConflictWizard_revertError,
            revertException.getMessage());
        return false;
      }
    }
    if (mainPage.getDeleteResource() != null) {
      try {
        mainPage.getDeleteResource().delete(true, new NullProgressMonitor());
      } catch (CoreException e) {
        SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        MessageDialog.openError(
            getShell(), Messages.ResolveTreeConflictWizard_deleteError, e.getMessage());
        return false;
      }
    }
    if (mainPage.getMarkResolved() || mainPage.refreshConflicts()) {
      try {
        if (mainPage.getMarkResolved()) {
          IResource[] resolvedResources = {treeConflict.getResource()};
          ResolveOperation resolveOperation =
              new ResolveOperation(
                  targetPart, resolvedResources, ISVNConflictResolver.Choice.chooseMerged) {

                protected boolean canRunAsJob() {
                  return false;
                }
              };
          resolveOperation.run();
        }

        if (mainPage.refreshConflicts()) {
          IResource[] refreshResources = {svnResource.getResource()};
          TreeConflictsView.refresh(refreshResources);
        }
      } catch (Exception e) {
        SVNUIPlugin.log(IStatus.ERROR, e.getMessage(), e);
        MessageDialog.openError(
            getShell(), Messages.ResolveTreeConflictWizard_markResolvedError, e.getMessage());
        return false;
      }
    }
    return true;
  }

  public SVNTreeConflict getTreeConflict() {
    return treeConflict;
  }

  public ISVNLocalResource getSvnResource() {
    return svnResource;
  }

  public boolean isAdded() {
    return added;
  }

  public ISVNStatus getLocalCopiedTo(boolean getAll) throws SVNException, SVNClientException {
    if (!copiedToRetrieved) {
      copiedTo =
          findLocalCopy(svnResource.getRepository(), svnResource.getUrl(), getStatuses(getAll));
      copiedToRetrieved = true;
    }
    return copiedTo;
  }

  static ISVNStatus findLocalCopy(
      ISVNRepositoryLocation repository, SVNUrl source, ISVNStatus[] candidates)
      throws SVNException, SVNClientException {
    // A suffix can name a different file or even a different repository. Leave
    // the wizard unselected unless exactly one copy has the original URL.
    if (source == null || repository == null || candidates == null) return null;
    // JavaHL may give us an escaped copy URL but an unescaped resource path.
    // SVNUrl.equals compares the internal paths, not their encoded form.
    String expected = source.toString();
    ISVNClientAdapter client = null;
    ISVNStatus match = null;
    try {
      for (ISVNStatus candidate : candidates) {
        if (!candidate.isCopied() || !SVNStatusKind.ADDED.equals(candidate.getTextStatus())) {
          continue;
        }
        if (client == null) client = repository.getSVNClient();
        ISVNInfo info = client.getInfoFromWorkingCopy(candidate.getFile());
        SVNUrl from = info == null ? null : info.getCopyUrl();
        if (from == null) return null;
        if (expected.equals(from.toString())) {
          if (match != null) return null;
          match = candidate;
        }
      }
      return match;
    } finally {
      if (client != null) repository.returnSVNClient(client);
    }
  }

  public ISVNStatus getRemoteCopiedTo(boolean getAll) throws Exception {
    if (!remoteCopiedToRetrieved) {
      SVNConflictVersion before = treeConflict.getConflictDescriptor().getSrcLeftVersion();
      SVNConflictVersion after = treeConflict.getConflictDescriptor().getSrcRightVersion();
      if (before == null || after == null || before.getReposURL() == null) return null;
      SVNUrl root = new SVNUrl(before.getReposURL());
      boolean deleted = treeConflict.getConflictDescriptor().getAction() == delete;
      String target = remoteCopyUrl(root, svnResource.getUrl(), getLogMessages(), deleted);
      if (target != null) {
        ISVNStatus match = null;
        for (ISVNStatus status : getStatuses(getAll)) {
          SVNUrl url = status.getUrl();
          if (url == null || !target.equals(url.toString())) continue;
          File destination = status.getFile();
          if (destination == null || !destination.exists()) continue;
          if (match != null) {
            match = null;
            break;
          }
          match = status;
        }
        remoteCopiedTo = match;
      }
      remoteCopiedToRetrieved = true;
    }
    return remoteCopiedTo;
  }

  static String remoteCopyUrl(
      SVNUrl root, SVNUrl source, ISVNLogMessage[] history, boolean deleted) {
    if (source == null || history == null) return null;
    String expected = source.toString();
    String target = null;
    for (ISVNLogMessage entry : history) {
      ISVNLogMessageChangePath[] changes = entry.getChangedPaths();
      if (changes == null) return null;
      // For an incoming delete, only a copy in that very revision is a move.
      // Older copies (including one at the starting revision) are unrelated.
      if (deleted && !deletesSource(root, expected, changes)) continue;
      for (ISVNLogMessageChangePath change : changes) {
        if (change.getAction() != 'A' || change.getCopySrcPath() == null) continue;
        if (!expected.equals(root.appendPath(change.getCopySrcPath()).toString())) continue;
        if (change.getPath() == null) return null;
        String next = root.appendPath(change.getPath()).toString();
        if (target != null && !target.equals(next)) return null;
        target = next;
      }
    }
    return target;
  }

  private static boolean deletesSource(
      SVNUrl root, String expected, ISVNLogMessageChangePath[] changes) {
    for (ISVNLogMessageChangePath change : changes) {
      if (change.getAction() == 'D'
          && change.getPath() != null
          && expected.equals(root.appendPath(change.getPath()).toString())) return true;
    }
    return false;
  }

  public ISVNStatus[] getAdds() throws SVNException {
    List adds = new ArrayList();
    statuses = getStatuses(false);
    for (int i = 0; i < statuses.length; i++) {
      if (statuses[i].getTextStatus().equals(SVNStatusKind.ADDED)) adds.add(statuses[i]);
    }
    ISVNStatus[] addArray = new ISVNStatus[adds.size()];
    adds.toArray(addArray);
    return addArray;
  }

  public boolean isCompare() {
    return compare;
  }

  private ISVNStatus[] getStatuses(boolean getAll) throws SVNException {
    if (statuses == null || (getAll && !allStatuses)) {
      IProject project = treeConflict.getResource().getProject();
      if (project == null) return new ISVNStatus[0];
      ISVNLocalResource svnProject = SVNWorkspaceRoot.getSVNResourceFor(project);
      GetStatusCommand command = new GetStatusCommand(svnProject, true, getAll);
      command.run(new NullProgressMonitor());
      statuses = command.getStatuses();
      allStatuses = getAll;
    }
    return statuses;
  }

  /** @return Returns the mergePath. */
  public File getMergePath() {
    return mergePath;
  }

  private ISVNLogMessage[] getLogMessages() throws Exception {
    if (logMessages == null) {
      ISVNClientAdapter svnClient = null;
      try {
        svnClient = svnResource.getRepository().getSVNClient();
        IProject project = treeConflict.getResource().getProject();
        ISVNLocalResource svnProject = SVNWorkspaceRoot.getSVNResourceFor(project);
        SVNRevision revision1 =
            new SVNRevision.Number(
                treeConflict.getConflictDescriptor().getSrcLeftVersion().getPegRevision());
        SVNRevision revision2 =
            new SVNRevision.Number(
                treeConflict.getConflictDescriptor().getSrcRightVersion().getPegRevision());
        logMessages = svnClient.getLogMessages(svnProject.getUrl(), revision1, revision2, true);
      } catch (Exception e) {
        throw e;
      } finally {
        svnResource.getRepository().returnSVNClient(svnClient);
      }
    }
    return logMessages;
  }

  class CompareCloseListener implements IPartListener2 {
    private String compareName;

    public CompareCloseListener(String compareName) {
      this.compareName = compareName;
    }

    public void partClosed(IWorkbenchPartReference partRef) {
      IWorkbenchPart part = partRef.getPart(false);
      if (part instanceof CompareEditor) {
        CompareEditor editor = (CompareEditor) part;
        IEditorInput input = editor.getEditorInput();
        String name = input.getName();
        if (name != null && name.startsWith(compareName)) {
          targetPart.getSite().getPage().removePartListener(this);
          if (MessageDialog.openQuestion(
              getShell(),
              Messages.ResolveTreeConflictWizard_editorClosed,
              Messages.ResolveTreeConflictWizard_promptToReolve
                  + treeConflict.getResource().getName()
                  + "?")) { //$NON-NLS-1$
            ResolveTreeConflictWizard wizard =
                new ResolveTreeConflictWizard(treeConflict, targetPart);
            WizardDialog dialog =
                new SizePersistedWizardDialog(
                    Display.getDefault().getActiveShell(),
                    wizard,
                    "ResolveTreeConflict"); //$NON-NLS-1$
            dialog.open();
          }
        }
      }
    }

    public void partActivated(IWorkbenchPartReference partRef) {}

    public void partBroughtToTop(IWorkbenchPartReference partRef) {}

    public void partDeactivated(IWorkbenchPartReference partRef) {}

    public void partHidden(IWorkbenchPartReference partRef) {}

    public void partInputChanged(IWorkbenchPartReference partRef) {}

    public void partOpened(IWorkbenchPartReference partRef) {}

    public void partVisible(IWorkbenchPartReference partRef) {}
  }
}
