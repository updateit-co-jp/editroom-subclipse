/*
 * Copyright (c) 2026 update it, Inc. All rights reserved.
 * SPDX-License-Identifier: EPL-1.0
 */
package jp.updateit.editroom.subclipse.ui;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.swt.widgets.Shell;
import jp.updateit.editroom.subclipse.core.CheckoutApproval;
import jp.updateit.subclipse.ui.Policy;
import jp.updateit.subclipse.ui.util.IPromptCondition;
import jp.updateit.subclipse.ui.util.PromptingDialog;

/** Capture every target before prompting, and propagate only the approved snapshots. */
public final class CheckoutConfirmation {
  private CheckoutConfirmation() {}

  public record Selection(IResource[] projects, Map<IProject, CheckoutApproval> approvals) {}

  public static Selection confirm(Shell shell, IResource[] resources, IPath root,
      IProgressMonitor monitor) throws IOException, InterruptedException {
    return confirm(shell, resources, root, monitor, false);
  }

  public static Selection confirmNewProject(Shell shell, IProject project)
      throws IOException, InterruptedException {
    return confirm(shell, new IProject[] {project}, null, null, true);
  }

  private static Selection confirm(Shell shell, IResource[] resources, IPath root,
      IProgressMonitor monitor, boolean newlyCreated) throws IOException, InterruptedException {
    Map<IProject, CheckoutApproval> snapshots = new HashMap<>();
    try {
      for (IResource resource : resources) {
        IProject project = (IProject) resource;
        snapshots.put(project, CheckoutApproval.capture(project, root,
            () -> monitor != null && monitor.isCanceled()));
      }
    } catch (java.util.concurrent.CancellationException e) {
      throw new InterruptedException();
    }
    IPromptCondition condition = condition(snapshots, newlyCreated);
    IResource[] accepted = new PromptingDialog(shell, resources, condition,
        Policy.bind("ReplaceWithAction.confirmOverwrite")).promptForMultiple();
    Map<IProject, CheckoutApproval> approvals = new HashMap<>();
    for (IResource resource : accepted) {
      IProject project = (IProject) resource;
      approvals.put(project, snapshots.get(project).confirmed());
    }
    return new Selection(accepted, Map.copyOf(approvals));
  }

  /** The question and its necessity must be based on the same snapshot, not later disk state. */
  static IPromptCondition condition(Map<IProject, CheckoutApproval> snapshots, boolean newlyCreated) {
    return new IPromptCondition() {
      public boolean needsPrompt(IResource project) {
        CheckoutApproval approval = snapshots.get(project);
        return approval.requiresConfirmation() && !(newlyCreated && approval.isEmptyNewProject());
      }

      public String promptMessage(IResource project) {
        CheckoutApproval approval = snapshots.get(project);
        boolean deletes = approval.registered()
            ? approval.path().equals(approval.registeredPath())
            : approval.path().equals(CheckoutApproval.defaultPath((IProject) project));
        if (!deletes) {
          return Policy.bind("AddToWorkspaceAction.confirmCheckoutTarget", approval.path().toString());
        }
        return Policy.bind(approval.registered()
            ? "AddToWorkspaceAction.thisResourceExists" : "AddToWorkspaceAction.thisExternalFileExists",
            approval.path().toString());
      }
    };
  }
}
