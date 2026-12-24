/**
 * ***************************************************************************** Copyright (c) 2003,
 * 2006 Subclipse project and others. All rights reserved. This program and the accompanying
 * materials are made available under the terms of the Eclipse Public License v1.0 which accompanies
 * this distribution, and is available at http://www.eclipse.org/legal/epl-v10.html
 *
 * <p>Contributors: Subclipse project committers - initial API and implementation
 * ****************************************************************************
 */
/* Modifications Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0. */
package jp.updateit.subclipse.ui.actions;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkingSet;
import org.eclipse.ui.actions.WorkspaceModifyOperation;
import jp.updateit.editroom.subclipse.core.CheckoutTargetNames;
import jp.updateit.subclipse.core.ISVNCoreConstants;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.core.ISVNRepositoryLocation;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.WorkspacePathValidator;
import jp.updateit.subclipse.ui.operations.CheckoutAsProjectOperation;
import jp.updateit.subclipse.ui.util.IPromptCondition;
import jp.updateit.editroom.subclipse.core.CheckoutApproval;
import jp.updateit.editroom.subclipse.ui.CheckoutConfirmation;
import org.tigris.subversion.svnclientadapter.SVNRevision;

/**
 * Add some remote resources to the workspace. Current implementation: -Works only for remote
 * folders -Does not prompt for project name; uses folder name instead
 */
public class CheckoutAsProjectAction extends WorkspaceAction {
  protected IProject[] localFolders;
  protected ISVNRemoteFolder[] remoteFolders;
  protected IResource[] projects;
  protected boolean proceed;
  protected Map<IProject, CheckoutApproval> checkoutApprovals = Map.of();
  private ISVNRemoteFolder[] selectedFolders;
  private String projectName;
  private String projectNamePrefix;
  private String projectNameSuffix;
  private SVNRevision svnRevision = SVNRevision.HEAD;
  private int depth = ISVNCoreConstants.DEPTH_INFINITY;
  private boolean ignoreExternals = false;
  private boolean force = true;
  private IWorkingSet[] workingSets;

  public CheckoutAsProjectAction() {
    super();
  }

  public CheckoutAsProjectAction(
      ISVNRemoteFolder[] selectedFolders, String projectName, Shell shell) {
    super();
    this.selectedFolders = selectedFolders;
    this.projectName = projectName;
    this.shell = shell;
  }

  public CheckoutAsProjectAction(
      ISVNRemoteFolder[] selectedFolders,
      String projectNamePrefix,
      String projectNameSuffix,
      Shell shell) {
    this(selectedFolders, null, shell);
    this.projectNamePrefix = projectNamePrefix;
    this.projectNameSuffix = projectNameSuffix;
  }

  public void setWorkingSets(IWorkingSet[] workingSets) {
    this.workingSets = workingSets;
  }

  /*
   * @see SVNAction#execute()
   */
  public void execute(IAction action) throws InvocationTargetException, InterruptedException {
    if (!WorkspacePathValidator.validateWorkspacePath()) return;
    checkoutSelectionIntoWorkspaceDirectory();
  }

  /**
   * checkout into a workspace directory, ie as a project
   *
   * @throws InvocationTargetException
   * @throws InterruptedException
   */
  protected void checkoutSelectionIntoWorkspaceDirectory()
      throws InvocationTargetException, InterruptedException {
    run(
        new WorkspaceModifyOperation() {
          public void execute(IProgressMonitor monitor)
              throws InterruptedException, InvocationTargetException {
            try {
              final ISVNRemoteFolder[] folders = getSelectedRemoteFolders();
              final boolean renameMultipleProjects = shouldRenameMultipleProjects();
              List targetProjects = new ArrayList();
              Map targetFolders = new HashMap();
              CheckoutTargetNames targetNames = new CheckoutTargetNames();

              monitor.beginTask(null, 100);
              for (int i = 0; i < folders.length; i++) {
                proceed = true;
                if (folders[i]
                    .getRepository()
                    .getRepositoryRoot()
                    .toString()
                    .equals(folders[i].getUrl().toString())) {
                  shell
                      .getDisplay()
                      .syncExec(
                          new Runnable() {
                            public void run() {
                              proceed =
                                  MessageDialog.openQuestion(
                                      shell,
                                      Policy.bind("CheckoutAsProjectAction.title"),
                                      Policy.bind(
                                          "AddToWorkspaceAction.checkingOutRoot")); //$NON-NLS-1$
                            }
                          });
                }
                if (proceed) {
                  IProject project;
                  if (renameMultipleProjects) {
                    String originalProjectName;
                    try {
                      originalProjectName = SVNWorkspaceRoot.getProjectName(folders[i], monitor);
                    } catch (Exception e) {
                      originalProjectName = folders[i].getName();
                    }
                    final String newProjectName = modifyProjectName(originalProjectName);
                    project = SVNWorkspaceRoot.getProject(newProjectName);
                  } else if (projectName == null) {
                    try {
                      project = SVNWorkspaceRoot.getProject(folders[i], monitor);
                    } catch (Exception e) {
                      project = SVNWorkspaceRoot.getProject(folders[i].getName());
                    }
                  } else {
                    project = SVNWorkspaceRoot.getProject(projectName);
                  }
                  targetNames.add(project.getName());
                  targetFolders.put(project.getName(), folders[i]);
                  targetProjects.add(project);
                } else return;
              }

              projects = (IResource[]) targetProjects.toArray(new IResource[targetProjects.size()]);

              // if a project with the same name already exist, we ask the user if he want to
              // overwrite it
              CheckoutConfirmation.Selection confirmed = CheckoutConfirmation.confirm(
                  getShell(), projects, null, monitor);
              projects = confirmed.projects();
              checkoutApprovals = confirmed.approvals();

              if (projects.length != 0) {
                localFolders = new IProject[projects.length];
                remoteFolders = new ISVNRemoteFolder[projects.length];
                for (int i = 0; i < projects.length; i++) {
                  localFolders[i] = (IProject) projects[i];
                  remoteFolders[i] = (ISVNRemoteFolder) targetFolders.get(projects[i].getName());
                }
              } else proceed = false;
            } catch (Exception e) {
              throw new InvocationTargetException(e);
            } finally {
              monitor.done();
            }
          }
        },
        true /* cancelable */,
        PROGRESS_DIALOG);
    if (proceed) {
      CheckoutAsProjectOperation checkoutAsProjectOperation =
          new CheckoutAsProjectOperation(getTargetPart(), remoteFolders, localFolders);
      checkoutAsProjectOperation.setCheckoutApprovals(checkoutApprovals);
      checkoutAsProjectOperation.setSvnRevision(svnRevision);
      checkoutAsProjectOperation.setDepth(depth);
      checkoutAsProjectOperation.setIgnoreExternals(ignoreExternals);
      checkoutAsProjectOperation.setForce(force);
      checkoutAsProjectOperation.setWorkingSets(workingSets);
      checkoutAsProjectOperation.run();
    }
  }

  /* (non-Javadoc)
   * @see jp.updateit.subclipse.ui.actions.WorkspaceAction#needsToSaveDirtyEditors()
   */
  @Override
  protected boolean needsToSaveDirtyEditors() {
    return false;
  }

  /*
   * @see TeamAction#isEnabled()
   */
  protected boolean isEnabled() {
    ISVNRemoteFolder[] resources = getSelectedRemoteFolders();
    if (resources.length == 0) return false;
    for (int i = 0; i < resources.length; i++) {
      if (resources[i] instanceof ISVNRepositoryLocation) return false;
    }
    return true;
  }
  /** @see jp.updateit.subclipse.ui.actions.SVNAction#getErrorTitle() */
  protected String getErrorTitle() {
    return Policy.bind("AddToWorkspaceAction.checkoutFailed"); // $NON-NLS-1$
  }

  protected static String getTaskName(ISVNRemoteFolder[] remoteFolders) {
    if (remoteFolders.length == 1) {
      ISVNRemoteFolder folder = remoteFolders[0];
      String label = folder.getRepositoryRelativePath();
      return Policy.bind("AddToWorkspace.taskName1", label); // $NON-NLS-1$
    } else {
      return Policy.bind(
          "AddToWorkspace.taskNameN", new Integer(remoteFolders.length).toString()); // $NON-NLS-1$
    }
  }

  /** get an IPromptCondition */
  public static IPromptCondition getOverwriteLocalAndFileSystemPrompt() {
    return getOverwriteLocalAndFileSystemPrompt(null);
  }

  /**
   * CheckoutCommand empties the target when it is the registered project, or the default folder of
   * an unregistered one. The wizard can select that folder as a custom location too.
   */
  protected static boolean deletesExistingFolder(IResource project, File selectedRoot) {
    IPath folder =
        project.exists()
            ? project.getLocation()
            : project.getParent().getLocation().append(project.getName());
    File target = new File(selectedRoot, project.getName());
    return folder != null && folder.toFile().getAbsoluteFile().equals(target.getAbsoluteFile());
  }

  protected static IPromptCondition getOverwriteLocalAndFileSystemPrompt(File selectedRoot) {
    return new IPromptCondition() {
      // prompt if resource in workspace exists or exists in local file system
      public boolean needsPrompt(IResource resource) {
        File localLocation = getFileLocation(resource);
        return resource.exists() || !Files.notExists(localLocation.toPath(), LinkOption.NOFOLLOW_LINKS);
      }

      public String promptMessage(IResource resource) {
        if (selectedRoot != null && !deletesExistingFolder(resource, selectedRoot))
          return Policy.bind(
              "AddToWorkspaceAction.confirmCheckoutTarget", getFileLocation(resource).getAbsolutePath()); // $NON-NLS-1$
        if (resource.exists()) {
          return Policy.bind(
              "AddToWorkspaceAction.thisResourceExists", resource.getName()); // $NON-NLS-1$
        } else {
          return Policy.bind(
              "AddToWorkspaceAction.thisExternalFileExists", resource.getName()); // $NON-NLS-1$
        }
      }

      private File getFileLocation(IResource resource) {
        return new File(
            selectedRoot != null ? selectedRoot : resource.getParent().getLocation().toFile(),
            resource.getName());
      }
    };
  }

  protected ISVNRemoteFolder[] getSelectedRemoteFolders() {
    if (selectedFolders != null) return selectedFolders;
    return super.getSelectedRemoteFolders();
  }

  public void setSvnRevision(SVNRevision svnRevision) {
    this.svnRevision = svnRevision;
  }

  public void setDepth(int depth) {
    this.depth = depth;
  }

  public void setIgnoreExternals(boolean ignoreExternals) {
    this.ignoreExternals = ignoreExternals;
  }

  public void setForce(boolean force) {
    this.force = force;
  }

  private String getProjectNamePrefix() {
    return projectNamePrefix;
  }

  private String getProjectNameSuffix() {
    return projectNameSuffix;
  }

  /**
   * @return <code>true</code>, if multiple projects should be checked out and project name prefix
   *     and/or suffix is specified
   */
  private boolean shouldRenameMultipleProjects() {
    final ISVNRemoteFolder[] folders = getSelectedRemoteFolders();
    return ((folders != null)
        && (folders.length > 1)
        && ((getProjectNamePrefix() != null) || (getProjectNameSuffix() != null)));
  }

  /**
   * Modifies the original project name to have an optional prefix and/or suffix.
   *
   * @param originalProjectName the project name to modify
   * @return the project name with optional prefix and/or suffix
   */
  private String modifyProjectName(String originalProjectName) {
    final StringBuffer buffer = new StringBuffer();
    if (getProjectNamePrefix() != null) {
      buffer.append(getProjectNamePrefix().trim());
    }
    buffer.append(originalProjectName);
    if (getProjectNameSuffix() != null) {
      buffer.append(getProjectNameSuffix().trim());
    }
    return buffer.toString();
  }
}
