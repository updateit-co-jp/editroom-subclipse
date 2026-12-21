/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * Licensed under the Eclipse Public License v1.0.
 */

package jp.updateit.subclipse.ui.actions;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import jp.updateit.subclipse.core.ISVNLocalFolder;
import jp.updateit.subclipse.core.ISVNLocalResource;
import jp.updateit.subclipse.core.SVNException;
import jp.updateit.subclipse.core.SVNProviderPlugin;
import jp.updateit.subclipse.core.resources.SVNWorkspaceRoot;
import jp.updateit.subclipse.ui.Policy;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.team.core.RepositoryProvider;
import org.tigris.subversion.clientadapter.Activator;
import org.tigris.subversion.clientadapter.KeepLocalSupport;

/** Separate, explicit Team action; never uses the normal Eclipse delete hook. */
public final class KeepLocalIgnoreAction extends WorkbenchWindowAction {
  @Override protected boolean isEnabledForMultipleResources() { return false; }
  @Override protected boolean isEnabledForAddedResources() { return false; }
  @Override protected boolean isEnabledForSVNResource(ISVNLocalResource r) throws SVNException {
    return r.getIResource() instanceof IFolder && super.isEnabledForSVNResource(r);
  }
  @Override protected boolean needsToSaveDirtyEditors() { return false; }
  @Override protected String getErrorTitle() { return Policy.bind("KeepLocal.title"); }

  @Override protected void execute(IAction action) throws InvocationTargetException, InterruptedException {
    IResource[] selected = getSelectedResources();
    if (selected.length != 1 || !(selected[0] instanceof IFolder dir)) return;
    if (super.needsToSaveDirtyEditors()) {
      MessageDialog.openWarning(getShell(), getErrorTitle(), Policy.bind("KeepLocal.dirtyEditor"));
      return;
    }
    Path[] approved = new Path[1];
    KeepLocalSupport.Prepared[] plan = new KeepLocalSupport.Prepared[1];
    run(monitor -> {
      try {
        validateResources(dir);
        if (!(Activator.getDefault().getClientWrapper(Activator.JAVAHL_CLIENT) instanceof KeepLocalSupport support))
          throw new IOException(Policy.bind("KeepLocal.noAdapter"));
        approved[0] = dir.getLocation().toFile().toPath();
        plan[0] = support.prepareKeepLocal(approved[0]);
      } catch (CoreException | IOException e) { throw new InvocationTargetException(e); }
    }, false, PROGRESS_DIALOG);

    // A delayed or accidental Enter must cancel, not stage a deletion.
    if (new MessageDialog(getShell(), getErrorTitle(), null,
        Policy.bind("KeepLocal.confirm", dir.getFullPath().toString(), dir.getParent().getFullPath().toString()),
        MessageDialog.WARNING, new String[] {Policy.bind("KeepLocal.stage"), Policy.bind("KeepLocal.cancel")}, 1)
        .open() != 0) return;

    run(monitor -> {
      try {
        IWorkspace workspace = dir.getWorkspace();
        IContainer parent = dir.getParent();
        workspace.run(m -> {
          validateResources(dir);
          if (!approved[0].equals(dir.getLocation().toFile().toPath())) throw unsafe(dir);
          try {
            plan[0].stage();
          } catch (IOException e) {
            throw new CoreException(Status.error(e.getMessage(), e));
          } finally {
            // The local file bytes do not change: a file-system refresh alone misses SVN metadata.
            refresh(dir, parent, m);
          }
        }, workspace.getRuleFactory().modifyRule(parent), IWorkspace.AVOID_UPDATE, monitor);
      } catch (CoreException e) {
        throw new InvocationTargetException(e);
      }
    }, false, PROGRESS_DIALOG);
    MessageDialog.openInformation(getShell(), getErrorTitle(), Policy.bind("KeepLocal.done"));
  }

  private static void refresh(IFolder dir, IContainer parent, IProgressMonitor monitor) {
    try {
      dir.refreshLocal(IResource.DEPTH_INFINITE, monitor);
      ((ISVNLocalFolder) SVNWorkspaceRoot.getSVNResourceFor(dir)).refreshStatus(true);
      SVNWorkspaceRoot.getSVNResourceFor(parent).refreshStatus();
    } catch (CoreException e) {
      // Do not hide the outcome of the mutating operation with a secondary refresh error.
      org.eclipse.core.runtime.Platform.getLog(KeepLocalIgnoreAction.class).warn(e.getMessage(), e);
    }
    SVNProviderPlugin.broadcastSyncInfoChanges(new IResource[] {parent, dir}, false);
  }

  private static void validateResources(IFolder dir) throws CoreException {
    IContainer parent = dir.getParent();
    if (!dir.isAccessible() || dir.isVirtual() || dir.isLinked(IResource.CHECK_ANCESTORS) || dir.getLocation() == null
        || parent.getLocation() == null || !parent.getLocation().append(dir.getName()).equals(dir.getLocation())
        || RepositoryProvider.getProvider(dir.getProject(), SVNProviderPlugin.getTypeId()) == null)
      throw unsafe(dir);
    dir.accept((org.eclipse.core.resources.IResourceVisitor) child -> {
      if (child.isLinked() || child.isVirtual()) throw unsafe(child);
      return true;
    }, IResource.DEPTH_INFINITE, IContainer.INCLUDE_HIDDEN | IContainer.INCLUDE_TEAM_PRIVATE_MEMBERS);
    Path target = dir.getLocation().toFile().toPath().normalize();
    for (IProject project : dir.getWorkspace().getRoot().getProjects()) {
      if (project.getLocation() != null && project.getLocation().toFile().toPath().normalize().startsWith(target))
        throw unsafe(project);
    }
  }

  private static CoreException unsafe(IResource resource) {
    return new CoreException(Status.error(Policy.bind("KeepLocal.unsafe", resource.getFullPath().toString())));
  }
}
