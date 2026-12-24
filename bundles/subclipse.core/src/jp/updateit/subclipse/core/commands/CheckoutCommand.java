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

package jp.updateit.subclipse.core.commands;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.team.core.TeamException;
import jp.updateit.editroom.subclipse.core.CheckoutTargetNames;
import jp.updateit.editroom.subclipse.core.ExistingFolderCleanup;
import jp.updateit.subclipse.core.ISVNCoreConstants;
import jp.updateit.subclipse.core.ISVNRemoteFolder;
import jp.updateit.subclipse.core.ISVNRunnable;
import jp.updateit.subclipse.core.Policy;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.client.OperationManager;
import jp.updateit.subclipse.core.client.OperationProgressNotifyListener;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.core.util.Util;
import org.tigris.subversion.svnclientadapter.ISVNClientAdapter;
import org.tigris.subversion.svnclientadapter.ISVNInfo;
import org.tigris.subversion.svnclientadapter.SVNClientException;
import org.tigris.subversion.svnclientadapter.SVNRevision;
import org.tigris.subversion.svnclientadapter.SVNUrl;
import jp.updateit.editroom.subclipse.core.CheckoutApproval;

/**
 * Checkout the remote resources into the local workspace as projects. Each resource will be checked
 * out into the corresponding project. You can use getProject to get a project for a given remote
 * Folder
 *
 * <p>Existing target contents are only overwritten with an explicit CheckoutApproval;
 * unregistered folders are isolated and cleaned by {@link ExistingFolderCleanup}.
 *
 * @author cedric chabanois (cchab at tigris.org)
 */
public class CheckoutCommand implements ISVNCommand {

  private ISVNRemoteFolder[] resources;

  private IProject[] projects;

  private IPath projectRoot;
  private Map<IProject, CheckoutApproval> approvals = Map.of();

  private SVNRevision svnRevision = SVNRevision.HEAD;

  private int depth = ISVNCoreConstants.DEPTH_INFINITY;
  private boolean ignoreExternals = false;
  private boolean force = true;

  private boolean refreshProjects = true;

  private List<IProject> createProjectList = new ArrayList<IProject>();
  private List<IProject> manageProjectList = new ArrayList<IProject>();

  public CheckoutCommand(ISVNRemoteFolder[] resources, IProject[] projects) {
    this(resources, projects, null);
  }

  public CheckoutCommand(ISVNRemoteFolder[] resources, IProject[] projects, IPath root) {
    this.resources = resources;
    this.projects = projects;
    this.projectRoot = root;
  }

  public void setCheckoutApprovals(Map<IProject, CheckoutApproval> approvals) {
    this.approvals = Map.copyOf(approvals);
  }

  protected void basicRun(
      final IProject project, ISVNRemoteFolder resource, final IProgressMonitor pm)
      throws SVNException {
    ISVNClientAdapter svnClient = null;
    boolean operationStarted = false;
    Throwable pending = null;
    if (pm != null) {
      pm.beginTask(null, 1000);
    }

    try {
      // Perform the checkout

      boolean createProject = false;

      CheckoutApproval approval = approvals.get(project);
      if (approval == null) throw new SVNException(Policy.bind("CheckoutCommand.approvalMissing", project.getName()));
      BooleanSupplier canceled = () -> pm != null && pm.isCanceled();
      approval.verify(project, projectRoot, canceled);
      svnClient = resource.getRepository().getSVNClient();
      OperationManager.getInstance()
          .beginOperation(svnClient, new OperationProgressNotifyListener(pm, svnClient));
      operationStarted = true;
      boolean cleared = scrubProject(resource, project, approval,
          (pm != null) ? Policy.subMonitorFor(pm, 100) : null);
      File destPath = approval.path().toFile();
      createProject = project.getLocation() == null;

      CheckoutApproval.Reservation reservation = null;
      if (cleared || !approval.existed()) {
        reservation = approval.reserveEmptyFolder(canceled);
      }
      if (createProject) {
        createProjectList.add(project);
      }

      checkoutProject(pm, resource, svnClient, destPath, approval, reservation, createProject);

      SVNWorkspaceRoot.setManagedBySubclipse(project);
      if (refreshProjects) {
        try {
          if (!project.exists()) {
            if (projectRoot == null) project.create(null);
            else {
              org.eclipse.core.resources.IProjectDescription description =
                  project.getWorkspace().newProjectDescription(project.getName());
              description.setLocation(org.eclipse.core.runtime.Path.fromOSString(destPath.getAbsolutePath()));
              project.create(description, null);
            }
          }
          if (!project.isOpen()) project.open(null);
        } catch (CoreException e1) {
          throw new SVNException("Cannot create project to checkout to", e1);
        }
        refreshProject(project, (pm != null) ? Policy.subMonitorFor(pm, 100) : null);
      } else {
        manageProjectList.add(project);
      }
    } catch (CancellationException e) {
      SVNException error = new SVNException(Policy.bind("CheckoutCommand.cleanupCanceled"), true);
      pending = error;
      throw error;
    } catch (IOException e) {
      SVNException error = new SVNException(Policy.bind("CheckoutCommand.approvalChanged", project.getName(), e.toString()), e);
      pending = error;
      throw error;
    } catch (SVNException | RuntimeException | Error e) {
      pending = e;
      throw e;
    } finally {
      try {
        // Match each begin, and do not release an operation lock when approval failed before
        // the client was acquired. Refresh before returning the client to the pool.
        if (operationStarted) OperationManager.getInstance().endOperation();
      } catch (SVNException | RuntimeException e) {
        if (pending != null) pending.addSuppressed(e);
        else throw e;
      } finally {
        if (svnClient != null) resource.getRepository().returnSVNClient(svnClient);
        if (pm != null) pm.done();
      }
    }
  }

  public List<IProject> getCreateProjectList() {
    return createProjectList;
  }

  /** @return Returns the manageProjectList. */
  public List<IProject> getManageProjectList() {
    return manageProjectList;
  }

  /**
   * @param pm
   * @param resource
   * @param svnClient
   * @param destPath
   * @throws SVNException
   */
  private void checkoutProject(
      final IProgressMonitor pm,
      ISVNRemoteFolder resource,
      ISVNClientAdapter svnClient,
      File destPath, CheckoutApproval approval, CheckoutApproval.Reservation reservation,
      boolean createProject)
      throws SVNException, IOException {
    final IProgressMonitor subPm = Policy.infiniteSubMonitorFor(pm, 800);
    try {
      subPm.beginTask("", Policy.INFINITE_PM_GUESS_FOR_CHECKOUT);

      // If checking out a specific revision, check to see if the location has changed in the
      // repository and adjust the URL if it has.
      SVNUrl url;
      if (svnRevision instanceof SVNRevision.Number) {
        url = Util.getUrlForRevision(resource, (SVNRevision.Number) svnRevision, subPm);
      } else {
        url = resource.getUrl();
      }

      BooleanSupplier canceled = () -> pm != null && pm.isCanceled();
      if (canceled.getAsBoolean()) throw new CancellationException();
      if (reservation != null) reservation.verify(canceled);
      else if (createProject) approval.verifyContents(canceled);
      else approval.verifyRoot(canceled);
      // A newly reserved folder was empty at confirmation; don't allow new obstructions.
      svnClient.checkout(url, destPath, svnRevision, depth, ignoreExternals, force && reservation == null);
    } catch (SVNClientException e) {
      throw new SVNException("cannot checkout", e.operationInterrupted());
    } finally {
      subPm.done();
    }
  }

  /*
   * (non-Javadoc)
   *
   * @see jp.updateit.subclipse.core.commands.ISVNCommand#run(org.eclipse.core.runtime.IProgressMonitor)
   */
  public void run(IProgressMonitor monitor) throws SVNException {
    CheckoutTargetNames.validate(projects);
    try {
      // Even direct API callers without a UI approval must establish absence for all targets
      // before starting the first checkout. A caller cannot implicitly approve deletion.
      Map<IProject, CheckoutApproval> checked = new HashMap<>();
      for (IProject project : projects) {
        CheckoutApproval approval = approvals.get(project);
        if (approval == null) approval = CheckoutApproval.capture(project, projectRoot,
            () -> monitor != null && monitor.isCanceled());
        approval.verify(project, projectRoot, () -> monitor != null && monitor.isCanceled());
        checked.put(project, approval);
      }
      approvals = Map.copyOf(checked);
      for (int i = 0; i < resources.length; i++) {
        final IProject project = projects[i];
        final ISVNRemoteFolder resource = resources[i];
        SVNProviderPlugin.run(
            new ISVNRunnable() {
              public void run(IProgressMonitor pm) throws SVNException {
                basicRun(project, resource, pm);
              } // run
            },
            projects[i],
            Policy.monitorFor(monitor));
      }
    } catch (IOException e) {
      throw new SVNException(Policy.bind("CheckoutCommand.approvalChanged", "", e.toString()), e);
    } catch (CancellationException e) {
      throw new SVNException(Policy.bind("CheckoutCommand.cleanupCanceled"), true);
    }
  }

  /*
   * Delete the target projects before checking out
   * @param monitor - may be null !
   */
  private boolean scrubProject(ISVNRemoteFolder resource, IProject project, CheckoutApproval approval,
      IProgressMonitor monitor) throws SVNException, IOException {
    if (project == null) {
      if (monitor != null) {
        monitor.done();
      }
      return false;
    }
    if (monitor != null) {
      monitor.beginTask("", 100);
      monitor.subTask(
          Policy.bind("SVNProvider.Scrubbing_local_project_1", project.getName())); // $NON-NLS-1$
    }
    try {
      BooleanSupplier canceled = () -> monitor != null && monitor.isCanceled();
      approval.verify(project, projectRoot, canceled);
      boolean targetExists = approval.existed();
      if (canceled.getAsBoolean()) throw new CancellationException();
      // A different target must never scrub or move the original registered project's contents.
      if (projectRoot != null && project.exists()
          && (!targetExists || !approval.path().equals(approval.registeredPath()))) {
        project.delete(IResource.NEVER_DELETE_PROJECT_CONTENT, monitor);
        project = null;
      }
      if (project != null && project.exists()) {
        if (!project.isOpen()) {
          project.open((monitor != null) ? Policy.subMonitorFor(monitor, 10) : null);
        }
        // We do not want to delete the project to avoid a project
        // deletion delta
        // We do not want to delete the .project to avoid core
        // exceptions
        // Determine and verify the entire deletion plan before unmapping or deleting anything.
        IResource[] children = project.members(IContainer.INCLUDE_TEAM_PRIVATE_MEMBERS);
        IProgressMonitor subMonitor = (monitor != null) ? Policy.subMonitorFor(monitor, 80) : null;
        if (subMonitor != null) {
          subMonitor.beginTask(null, children.length * 100);
        }
        ISVNClientAdapter clientSilent = null;
        List<IResource> toDelete = new ArrayList<>();
        try {
          for (int j = 0; j < children.length; j++) {
            if (canceled.getAsBoolean()) throw new CancellationException();
            if (!children[j].getName().equals(".project")) { // $NON-NLS-1$
              if (clientSilent == null) clientSilent = SVNProviderPlugin.getPlugin().getSVNClient();
              ISVNInfo info = null;
              try {
                SVNUrl url =
                    new SVNUrl(
                        resource.getUrl().toString() + "/" + children[j].getProjectRelativePath());
                try {
                  SVNProviderPlugin.disableConsoleLogging();
                  info = clientSilent.getInfo(url);
                } catch (SVNClientException e2) {
                } finally {
                  SVNProviderPlugin.enableConsoleLogging();
                }
              } catch (MalformedURLException e1) {
              }
              if (info != null) toDelete.add(children[j]);
            }
          }
          approval.verifyChildren(toDelete, canceled);
          if (!toDelete.isEmpty()) approval.verifyRegisteredIdentity(canceled);
          if (canceled.getAsBoolean()) throw new CancellationException();
          // The full plan is safe. Recheck every child immediately before its removal,
          // since an external process could still change a target after preflight.
          if (RepositoryProvider.getProvider(project) != null) RepositoryProvider.unmap(project);
          for (IResource child : toDelete) {
            approval.verifyChildren(List.of(child), canceled);
            child.delete(true /* force */,
                (subMonitor != null) ? Policy.subMonitorFor(subMonitor, 100) : null);
          }
        } catch (CheckoutApproval.LinkedContentException e) {
          throw new SVNException(Policy.bind("CheckoutCommand.linkedChild", e.path()), e);
        } finally {
          if (subMonitor != null) {
            subMonitor.done();
          }
          SVNProviderPlugin.getPlugin().getSVNClientManager().returnSVNClient(clientSilent);
        }
      } else if (project != null && targetExists
          && approval.path().equals(CheckoutApproval.defaultPath(project))) {
        try {
          approval.deleteConfirmedFolder(canceled);
        } catch (IOException e) {
          throw new SVNException(Policy.bind("CheckoutCommand.cleanupFailed",
              approval.path().toString(), e.toString()), e);
        }
        return true;
      }
      return false;
    } catch (SVNException e) {
      throw e; // Wrapping it again would lose the cancellation flag.
    } catch (CoreException e) {
      throw SVNException.wrapException(e);
    } finally {
      if (monitor != null) {
        monitor.subTask(" ");
        monitor.done();
      }
    }
  }

  /*
   * Bring the provided projects into the workspace
   */
  private void refreshProject(IProject project, IProgressMonitor monitor) throws SVNException {
    if (monitor != null) {
      monitor.beginTask("", 100); // $NON-NLS-1$
      monitor.subTask(Policy.bind("SVNProvider.Creating_project_1", project.getName()));
    }
    try {
      // Register the project with Team
      RepositoryProvider.map(project, SVNProviderPlugin.getTypeId());
      RepositoryProvider.getProvider(project, SVNProviderPlugin.getTypeId());
    } catch (TeamException e) {
      throw new SVNException("Cannot map the project with svn provider", e);
    } finally {
      if (monitor != null) {
        monitor.subTask(" ");
        monitor.done();
      }
    }
  }

  public void setSvnRevision(SVNRevision svnRevision) {
    this.svnRevision = svnRevision;
  }

  public void setRefreshProjects(boolean refreshProjects) {
    this.refreshProjects = refreshProjects;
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
}
